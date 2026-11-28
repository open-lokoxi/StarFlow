package com.starflow.ui.entry;

import java.lang.reflect.InvocationTargetException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.commit.NotificationFailure;
import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryViewDraftRetentionTest {
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-11-19T08:00:00Z"), ZoneOffset.UTC);
    private static final Category EXPENSE_CATEGORY = DomainFixtures.category();
    private static final Category INCOME_CATEGORY = DomainFixtures.incomeCategory();
    private static final Tag TAG = DomainFixtures.tag();

    @Test
    void savesCompleteExplicitDraftAndRestoresEverySelection() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        EntryView view = newView(new FakeBillService(), store, snapshot(false));
        setValidDraft(view);
        UUID submissionId = onEventDispatchThread(view::submissionId);
        onEventDispatchThread(() -> {
            view.setSelectedTags(List.of(TAG.id()));
            view.selectPaymentMethod(PaymentMethod.CASH);
            return null;
        });
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.saveDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertTrue(completion.get());
        assertEquals(submissionId, store.draft.submissionId());
        assertEquals(EXPENSE_CATEGORY.id(), store.draft.categoryId());
        assertEquals(List.of(TAG.id()), store.draft.tagIds());
        assertEquals("CASH", store.draft.paymentMethod());
        assertFalse(store.accessedOnEdt);

        EntryView restored = newView(new FakeBillService(), store, snapshot(false));
        onEventDispatchThread(() -> {
            restored.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(restored::isBusy));

        assertEquals(submissionId, onEventDispatchThread(restored::submissionId));
        assertEquals(EXPENSE_CATEGORY.id(), onEventDispatchThread(restored::selectedCategoryId));
        assertEquals(List.of(TAG.id()), onEventDispatchThread(restored::selectedTagIds));
        assertEquals(PaymentMethod.CASH, onEventDispatchThread(restored::selectedPaymentMethod));
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(restored, 0).getText()));
    }

    @Test
    void restoredDraftKeepsFieldsButClearsNewlyDisabledCategoryForReconfirmation() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        UUID submissionId = UUID.randomUUID();
        store.draft = new EntryDraft(submissionId, BillType.EXPENSE, "88.00", "2026-11-19",
                "08:30:00", "校园午餐", EXPENSE_CATEGORY.id(), List.of(TAG.id()), "WECHAT", "备注");
        EntryView view = newView(new FakeBillService(), store, snapshot(true));

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertEquals("88.00", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals("校园午餐", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 3).getText()));
        assertNull(onEventDispatchThread(view::selectedCategoryId));
        assertEquals(PaymentMethod.WECHAT, onEventDispatchThread(view::selectedPaymentMethod));
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("重新确认"));
    }

    @Test
    void abandoningEditRestoresPersistedDraftInsteadOfLeavingStaleEditState() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "草稿午餐", EXPENSE_CATEGORY.id(), List.of(TAG.id()), "CASH",
                "已保存草稿");
        EntryView view = newView(new FakeBillService(), store, snapshot(false));

        onEventDispatchThread(() -> {
            view.startEditing(DomainFixtures.bill(), snapshot(false));
            view.abandonEditing();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertFalse(onEventDispatchThread(view::isEditing));
        assertEquals(1, store.loadCalls.get());
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals("已保存草稿", onEventDispatchThread(
                () -> EntryViewTestSupport.textArea(view).getText()));
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void editingCategoryOptionsNeverIncludeIncompatibleCategories() {
        EntryView view = newView(new FakeBillService(), null, snapshot(false));
        onEventDispatchThread(() -> {
            view.startEditing(DomainFixtures.bill(), snapshot(false));
            EntryViewTestSupport.checkBox(view, "收入").doClick();
            return null;
        });

        List<String> labels = onEventDispatchThread(
                () -> EntryViewTestSupport.comboOptionLabels(view, "CategoryChoice"));
        assertFalse(labels.stream().anyMatch(label -> label.contains(EXPENSE_CATEGORY.name())));
        assertTrue(labels.stream().anyMatch(label -> label.contains(INCOME_CATEGORY.name())));
        assertNull(onEventDispatchThread(view::selectedCategoryId));
    }

    @Test
    void editingKeepsItsOriginalDisabledCategoryAvailableForConfirmation() {
        AppSnapshot disabledSnapshot = snapshot(true);
        EntryView view = newView(new FakeBillService(), null, disabledSnapshot);

        onEventDispatchThread(() -> {
            view.startEditing(DomainFixtures.bill(), disabledSnapshot);
            return null;
        });

        List<String> labels = onEventDispatchThread(
                () -> EntryViewTestSupport.comboOptionLabels(view, "CategoryChoice"));
        assertTrue(labels.stream().anyMatch(label -> label.contains("已停用")));
        assertEquals(EXPENSE_CATEGORY.id(), onEventDispatchThread(view::selectedCategoryId));
    }

    @Test
    void overlongNoteIsRejectedBeforeCallingTheBillService() {
        FakeBillService service = new FakeBillService();
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);
        onEventDispatchThread(() -> {
            EntryViewTestSupport.textArea(view).setText("备".repeat(501));
            return null;
        });

        pressBillSave(view);

        assertEquals(0, service.createCalls.get());
        assertEquals(501, onEventDispatchThread(
                () -> EntryViewTestSupport.textArea(view).getText().length()));
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("修正"));
    }

    @Test
    void failedExplicitSaveKeepsFormAndBlocksLeaving() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.saveFailure = storageFailure("disk is read only");
        EntryView view = newView(new FakeBillService(), store, snapshot(false));
        setValidDraft(view);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.saveDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertFalse(completion.get());
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
    }

    @Test
    void explicitNoSaveClearsFileAndFormOffTheEdt() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = draft("already saved");
        EntryView view = newView(new FakeBillService(), store, snapshot(false));
        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.discardDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertTrue(completion.get());
        assertNull(store.draft);
        assertFalse(store.accessedOnEdt);
        assertFalse(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void failedNoSaveKeepsFormAndPreventsLeaving() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.clearFailure = storageFailure("cannot delete draft");
        EntryView view = newView(new FakeBillService(), store, snapshot(false));
        setValidDraft(view);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.discardDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertFalse(completion.get());
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
    }

    @Test
    void failedBillSubmissionRetainsFormAndUsesSameSubmissionId() {
        FakeBillService service = new FakeBillService();
        service.createResult = new Result.Failure<>(ErrorCode.STORAGE_WRITE_FAILED,
                "无法写入账本。", List.of(), null, null, storageFailure("failed"));
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);
        UUID submissionId = onEventDispatchThread(view::submissionId);

        pressBillSave(view);

        assertEquals(1, service.createCalls.get());
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals(submissionId, onEventDispatchThread(view::submissionId));
        assertFalse(onEventDispatchThread(view::hasUnresolvedDraftCleanup));
        assertTrue(onEventDispatchThread(view::isSaveEnabled));
    }

    @Test
    void successfulSubmissionClearsDraftOnlyAfterCommitAndGeneratesNextSubmissionId() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        FakeBillService service = new FakeBillService();
        EntryView view = newView(service, store, snapshot(false));
        setValidDraft(view);
        onEventDispatchThread(() -> {
            view.setSelectedTags(List.of(TAG.id()));
            view.selectPaymentMethod(PaymentMethod.CASH);
            return null;
        });
        UUID submissionId = onEventDispatchThread(view::submissionId);

        pressBillSave(view);

        assertEquals(1, service.createCalls.get());
        assertEquals(1, store.clearCalls.get());
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 3).getText()));
        assertTrue(onEventDispatchThread(view::selectedTagIds).isEmpty());
        assertEquals(EXPENSE_CATEGORY.id(), onEventDispatchThread(view::selectedCategoryId));
        assertEquals(PaymentMethod.CASH, onEventDispatchThread(view::selectedPaymentMethod));
        assertNotEquals(submissionId, onEventDispatchThread(view::submissionId));
        assertFalse(onEventDispatchThread(view::hasDirtyDraft));
    }

    @Test
    void committedFalseIsTreatedAsIdempotentSuccess() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        FakeBillService service = new FakeBillService();
        service.createResult = new Result.Success<>(CommandSuccess.alreadyApplied(
                DomainFixtures.bill(), 7));
        EntryView view = newView(service, store, snapshot(false));
        setValidDraft(view);

        pressBillSave(view);

        assertEquals(1, service.createCalls.get());
        assertEquals(1, store.clearCalls.get());
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("未重复"));
    }

    @Test
    void warningsAreNoticeOnlyAndDoNotResubmit() {
        FakeBillService service = new FakeBillService();
        service.createResult = new Result.Success<>(CommandSuccess.committed(
                DomainFixtures.bill(), 2,
                List.of(new NotificationFailure(0, new IllegalStateException("listener")))));
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);

        pressBillSave(view);

        assertEquals(1, service.createCalls.get());
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("通知警告"));
    }

    @Test
    void successfulBillWithFailedDraftCleanupCannotResubmitAndCanRetryCleanup() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.clearFailure = storageFailure("cannot delete draft");
        FakeBillService service = new FakeBillService();
        EntryView view = newView(service, store, snapshot(false));
        setValidDraft(view);

        pressBillSave(view);

        assertEquals(1, service.createCalls.get());
        assertTrue(onEventDispatchThread(view::hasUnresolvedDraftCleanup));
        assertFalse(onEventDispatchThread(view::isSaveEnabled));
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
        store.clearFailure = null;
        onEventDispatchThread(() -> {
            EntryViewTestSupport.button(view, "重试清理已提交草稿").doClick();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertFalse(onEventDispatchThread(view::hasUnresolvedDraftCleanup));
        assertEquals(2, store.clearCalls.get());
    }

    @Test
    void duplicateBillClickDuringCommitSubmitsOnlyOnceAndDisablesInputs() {
        CountDownLatch release = new CountDownLatch(1);
        FakeBillService service = new FakeBillService();
        service.createBlocking = release;
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);

        onEventDispatchThread(() -> {
            EntryViewTestSupport.saveButton(view).doClick();
            EntryViewTestSupport.saveButton(view).doClick();
            return null;
        });
        assertTrue(onEventDispatchThread(view::isSubmitting));
        assertFalse(onEventDispatchThread(view::isSaveEnabled));
        assertFalse(onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).isEnabled()));
        assertFalse(onEventDispatchThread(
                () -> EntryViewTestSupport.checkBox(view, "收入").isEnabled()));
        release.countDown();
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertEquals(1, service.createCalls.get());
    }

    @Test
    void changingToIncomeKeepsTagsAndClearsOnlyIncompatibleCategory() {
        FakeBillService service = new FakeBillService();
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);
        onEventDispatchThread(() -> {
            view.setSelectedTags(List.of(TAG.id()));
            EntryViewTestSupport.checkBox(view, "收入").doClick();
            return null;
        });

        assertEquals(List.of(TAG.id()), onEventDispatchThread(view::selectedTagIds));
        assertNull(onEventDispatchThread(view::selectedCategoryId));
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("不兼容"));

        onEventDispatchThread(() -> {
            view.selectCategory(INCOME_CATEGORY.id());
            view.selectPaymentMethod(PaymentMethod.ALIPAY);
            return null;
        });
        pressBillSave(view);

        assertEquals(INCOME_CATEGORY.id(), service.lastCreate.categoryId());
        assertEquals(BillType.INCOME, service.lastCreate.type());
        assertEquals(List.of(TAG.id()), service.lastCreate.tagIds());
        assertEquals(PaymentMethod.ALIPAY, service.lastCreate.paymentMethod());
    }

    @Test
    void tagSelectionIsCappedAtTen() {
        AppSnapshot snapshot = snapshotWithTags(11);
        EntryView view = newView(new FakeBillService(), null, snapshot);
        setValidDraft(view);
        List<UUID> allTags = snapshot.data().tags().stream().map(Tag::id).toList();

        onEventDispatchThread(() -> {
            view.setSelectedTags(allTags);
            return null;
        });

        assertEquals(10, onEventDispatchThread(view::selectedTagIds).size());
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("10"));
    }

    @Test
    void editingUsesUpdateServiceAndNeverReadsOrWritesDraft() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        FakeBillService service = new FakeBillService();
        EntryView view = newView(service, store, snapshot(false));
        Bill bill = DomainFixtures.bill();
        AtomicReference<Bill> saved = new AtomicReference<>();
        onEventDispatchThread(() -> {
            view.setEditSavedAction(saved::set);
            view.startEditing(bill, snapshot(false));
            return null;
        });

        assertTrue(onEventDispatchThread(view::isEditing));
        assertFalse(onEventDispatchThread(view::hasDirtyDraft));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setAmount(view, "35.20");
            return null;
        });
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));

        AtomicReference<Boolean> draftSaved = new AtomicReference<>();
        onEventDispatchThread(() -> {
            view.saveDraft(draftSaved::set);
            return null;
        });
        assertEquals(Boolean.FALSE, draftSaved.get());
        assertEquals(0, store.saveCalls.get());
        assertNull(store.draft);

        pressBillSave(view);

        assertEquals(0, service.createCalls.get());
        assertEquals(1, service.updateCalls.get());
        assertEquals(bill.id(), service.lastUpdate.billId());
        assertEquals(3520L, service.lastUpdate.amountCent());
        assertEquals(bill.id(), saved.get().id());
        assertFalse(onEventDispatchThread(view::hasDirtyDraft));
    }

    @Test
    void staleSnapshotKeepsInputAndDoesNotAutomaticallyReplay() throws Exception {
        FakeBillService service = new FakeBillService();
        service.createResult = Result.Failure.of(ErrorCode.STALE_SNAPSHOT, "快照已变化。");
        EntryView view = newView(service, null, snapshot(false));
        setValidDraft(view);

        pressBillSave(view);
        Thread.sleep(100);

        assertEquals(1, service.createCalls.get());
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("重新确认"));
    }

    @Test
    void staleEditRefreshUsesLatestRevisionOnExplicitRetryOnly() {
        FakeBillService service = new FakeBillService();
        service.updateResult = Result.Failure.of(ErrorCode.STALE_SNAPSHOT, "快照已变化。");
        AtomicReference<AppSnapshot> current = new AtomicReference<>(snapshot(false, 4));
        EntryView view = newViewWithSnapshotSource(service, current::get);
        onEventDispatchThread(() -> {
            view.setSnapshotRefreshAction(() -> current.set(snapshot(false, 5)));
            view.startEditing(DomainFixtures.bill(), current.get());
            EntryViewTestSupport.setAmount(view, "35.20");
            return null;
        });

        pressBillSave(view);

        assertEquals(1, service.updateCalls.get());
        assertEquals(4, service.lastUpdate.baseRevision());
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("不会自动重放"));

        service.updateResult = new Result.Success<>(CommandSuccess.committed(
                DomainFixtures.bill(), 5, List.of()));
        pressBillSave(view);

        assertEquals(2, service.updateCalls.get());
        assertEquals(5, service.lastUpdate.baseRevision());
    }

    @Test
    void discardingPersistedDraftRotatesSubmissionIdBeforeNextEntry() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "草稿午餐", EXPENSE_CATEGORY.id(), List.of(TAG.id()), "CASH",
                "已保存草稿");
        EntryView view = newView(new FakeBillService(), store, snapshot(false));

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
        UUID staleSubmissionId = onEventDispatchThread(view::submissionId);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.discardDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertTrue(completion.get());
        assertTrue(store.draft == null);
        assertNotEquals(staleSubmissionId, onEventDispatchThread(view::submissionId));
    }

    @Test
    void deletingATagFromTheSnapshotRequiresReconfirmationOfTheDraft() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "草稿午餐", EXPENSE_CATEGORY.id(), List.of(TAG.id()), "CASH",
                "已保存草稿");
        AtomicReference<AppSnapshot> current = new AtomicReference<>(snapshot(false));
        EntryView view = onEventDispatchThread(() -> new EntryView(FIXED_CLOCK, current::get,
                new EntryPresenter(new FakeBillService()), new EntryDraftService(store)));

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
        assertEquals(List.of(TAG.id()), onEventDispatchThread(view::selectedTagIds));

        current.set(snapshotWithoutTags(6));
        onEventDispatchThread(() -> {
            view.reconcileSelections();
            return null;
        });

        assertTrue(onEventDispatchThread(view::selectedTagIds).isEmpty());
        assertTrue(onEventDispatchThread(view::statusTextForTest).contains("重新确认"));
    }

    private static EntryView newView(FakeBillService service, InMemoryDraftStore store,
                                     AppSnapshot snapshot) {
        EntryDraftService draftService = store == null ? null : new EntryDraftService(store);
        return onEventDispatchThread(() -> new EntryView(FIXED_CLOCK, () -> snapshot,
                new EntryPresenter(service), draftService));
    }

    private static EntryView newViewWithSnapshotSource(FakeBillService service,
                                                       java.util.function.Supplier<AppSnapshot> snapshots) {
        return onEventDispatchThread(() -> new EntryView(FIXED_CLOCK, snapshots,
                new EntryPresenter(service), null));
    }

    private static void setValidDraft(EntryView view) {
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(view);
            if (view.selectedCategoryId() == null) {
                view.selectCategory(EXPENSE_CATEGORY.id());
            }
            return null;
        });
    }

    private static EntryDraft draft(String note) {
        return new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "校园午餐", EXPENSE_CATEGORY.id(), List.of(TAG.id()), "CASH", note);
    }

    private static AppSnapshot snapshot(boolean disableExpenseCategory) {
        return snapshot(disableExpenseCategory, 4);
    }

    private static AppSnapshot snapshot(boolean disableExpenseCategory, long revision) {
        Category expense = disableExpenseCategory
                ? new Category(EXPENSE_CATEGORY.id(), EXPENSE_CATEGORY.name(),
                        EXPENSE_CATEGORY.scope(), EXPENSE_CATEGORY.iconKey(),
                        EXPENSE_CATEGORY.colorHex(), false, false,
                        EXPENSE_CATEGORY.createdAt(),
                        EXPENSE_CATEGORY.updatedAt())
                : EXPENSE_CATEGORY;
        Category fallback = DomainFixtures.defaultCategory();
        Settings settings = new Settings(ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(),
                CalendarMetric.EXPENSE, EXPENSE_CATEGORY.id(), List.of(TAG.id()),
                INCOME_CATEGORY.id(), disableExpenseCategory ? fallback.id() : EXPENSE_CATEGORY.id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                disableExpenseCategory
                        ? List.of(expense, INCOME_CATEGORY, fallback)
                        : List.of(expense, INCOME_CATEGORY),
                List.of(TAG), List.of(), settings);
        return new AppSnapshot(revision, data, FIXED_CLOCK);
    }

    private static AppSnapshot snapshotWithTags(int count) {
        List<Tag> tags = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            tags.add(new Tag(UUID.nameUUIDFromBytes(("tag-" + index).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    "标签" + (index + 1), "#65846A", true,
                    DomainFixtures.NOW, DomainFixtures.NOW));
        }
        Settings settings = new Settings(ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(),
                CalendarMetric.EXPENSE, EXPENSE_CATEGORY.id(), List.of(),
                INCOME_CATEGORY.id(), EXPENSE_CATEGORY.id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(EXPENSE_CATEGORY, INCOME_CATEGORY), tags, List.of(), settings);
        return new AppSnapshot(5, data, FIXED_CLOCK);
    }

    private static AppSnapshot snapshotWithoutTags(long revision) {
        Settings settings = new Settings(ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(),
                CalendarMetric.EXPENSE, EXPENSE_CATEGORY.id(), List.of(),
                INCOME_CATEGORY.id(), EXPENSE_CATEGORY.id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(EXPENSE_CATEGORY, INCOME_CATEGORY), List.of(), List.of(), settings);
        return new AppSnapshot(revision, data, FIXED_CLOCK);
    }

    private static StorageException storageFailure(String message) {
        return new StorageException(StorageException.StorageFailure.WRITE_FAILED, message);
    }

    private static void pressBillSave(EntryView view) {
        onEventDispatchThread(() -> {
            EntryViewTestSupport.saveButton(view).doClick();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
    }

    private static void waitUntil(Callable<Boolean> condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try {
                if (condition.call()) {
                    return;
                }
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Timed out waiting for condition");
    }

    private static <T> T onEventDispatchThread(Callable<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(task.call());
                } catch (Throwable throwable) {
                    failure.set(throwable);
                }
            });
        } catch (InterruptedException | InvocationTargetException exception) {
            throw new AssertionError(exception);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    private static final class InMemoryDraftStore implements EntryDraftStore {
        private volatile EntryDraft draft;
        private volatile RuntimeException loadFailure;
        private volatile RuntimeException saveFailure;
        private volatile RuntimeException clearFailure;
        private volatile boolean accessedOnEdt;
        private final AtomicInteger loadCalls = new AtomicInteger();
        private final AtomicInteger saveCalls = new AtomicInteger();
        private final AtomicInteger clearCalls = new AtomicInteger();

        @Override
        public Optional<EntryDraft> load() {
            loadCalls.incrementAndGet();
            accessedOnEdt |= SwingUtilities.isEventDispatchThread();
            if (loadFailure != null) {
                throw loadFailure;
            }
            return Optional.ofNullable(draft);
        }

        @Override
        public void save(EntryDraft draft) {
            accessedOnEdt |= SwingUtilities.isEventDispatchThread();
            saveCalls.incrementAndGet();
            if (saveFailure != null) {
                throw saveFailure;
            }
            this.draft = draft;
        }

        @Override
        public void clear() {
            accessedOnEdt |= SwingUtilities.isEventDispatchThread();
            clearCalls.incrementAndGet();
            if (clearFailure != null) {
                throw clearFailure;
            }
            draft = null;
        }
    }

    private static final class FakeBillService implements BillService {
        private volatile Result<CommandSuccess<Bill>> createResult =
                new Result.Success<>(CommandSuccess.committed(DomainFixtures.bill(), 1, List.of()));
        private volatile Result<CommandSuccess<Bill>> updateResult =
                new Result.Success<>(CommandSuccess.committed(DomainFixtures.bill(), 1, List.of()));
        private volatile CountDownLatch createBlocking;
        private final AtomicInteger createCalls = new AtomicInteger();
        private final AtomicInteger updateCalls = new AtomicInteger();
        private volatile CreateBillCommand lastCreate;
        private volatile UpdateBillCommand lastUpdate;

        @Override
        public Result<CommandSuccess<Bill>> create(CreateBillCommand command) {
            createCalls.incrementAndGet();
            lastCreate = command;
            CountDownLatch blocking = createBlocking;
            if (blocking != null) {
                try {
                    if (!blocking.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test did not release submission");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("submission interrupted", exception);
                }
            }
            return createResult;
        }

        @Override
        public Result<CommandSuccess<Bill>> update(UpdateBillCommand command) {
            updateCalls.incrementAndGet();
            lastUpdate = command;
            return updateResult;
        }

        @Override
        public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }
    }
}
