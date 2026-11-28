package com.starflow.ui.entry;

import java.lang.reflect.InvocationTargetException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryViewDraftRetentionTest {
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-11-19T08:00:00Z"), ZoneOffset.UTC);

    @Test
    void savesOneExplicitDraftOffTheEdt() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        EntryView view = newView(acceptingService(), store);
        setValidDraft(view);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.saveDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertTrue(completion.get());
        assertEquals("12.30", store.draft.amount());
        assertEquals(1, store.saveCalls.get());
        assertFalse(store.accessedOnEdt);
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void editingFormDoesNotPersistDraftAutomatically() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        EntryView view = newView(acceptingService(), store);
        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
        setValidDraft(view);

        assertNull(store.draft);
        assertEquals(0, store.saveCalls.get());
        assertFalse(store.accessedOnEdt);
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
    }

    @Test
    void failedExplicitSaveKeepsFormAndBlocksLeaving() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.saveFailure = storageFailure("disk is read only");
        EntryView view = newView(acceptingService(), store);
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
        EntryView view = newView(acceptingService(), store);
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
        assertEquals(1, store.clearCalls.get());
        assertFalse(store.accessedOnEdt);
        assertFalse(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void failedNoSaveKeepsFormAndPreventsLeaving() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.clearFailure = storageFailure("cannot delete draft");
        EntryView view = newView(acceptingService(), store);
        setValidDraft(view);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.discardDraft(completion::set);
            return null;
        });
        waitUntil(() -> completion.get() != null);

        assertFalse(completion.get());
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void loadsSavedDraftAsynchronouslyAndRestoresIt() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(BillType.INCOME, "88.00", "2026-11-19",
                "09:10:11", "退款", "ALIPAY", "已确认保存");
        EntryView view = newView(acceptingService(), store);

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertEquals("88.00", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals("09:10:11", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 2).getText()));
        assertTrue(onEventDispatchThread(
                () -> EntryViewTestSupport.checkBox(view, "收入").isSelected()));
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void emptyPersistedDraftStillCountsAsPending() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(BillType.EXPENSE, "", "", "", "", "", "");
        EntryView view = newView(acceptingService(), store);

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertFalse(onEventDispatchThread(view::hasDirtyDraft));
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void corruptDraftIsNotSilentlyCleared() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.loadFailure = new StorageException(StorageException.StorageFailure.INVALID_DATA,
                "invalid JSON");
        EntryView view = newView(acceptingService(), store);

        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertEquals(0, store.clearCalls.get());
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
    }

    @Test
    void cannotReplaceUnreadableDraftWithAnEmptyDraftByChoosingSave() throws Exception {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.loadFailure = new StorageException(StorageException.StorageFailure.INVALID_DATA,
                "invalid JSON");
        EntryView view = newView(acceptingService(), store);
        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.saveDraft(completion::set);
            return null;
        });

        assertEquals(Boolean.FALSE, completion.get());
        assertEquals(0, store.saveCalls.get());
        assertEquals(0, store.clearCalls.get());
        assertTrue(onEventDispatchThread(view::hasPendingDraft));
    }

    @Test
    void failedBillSubmissionRetainsFormAndPersistedDraft() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = draft("saved before submit");
        EntryService rejectingService = entry -> Result.Failure.of(
                ErrorCode.STORAGE_WRITE_FAILED, "ledger save failed");
        EntryView view = newView(rejectingService, store);
        setValidDraft(view);

        pressBillSave(view);

        assertEquals(0, store.clearCalls.get());
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
    }

    @Test
    void successfulBillSubmissionClearsDraftOnlyAfterCommitSucceeds() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = draft("saved before submit");
        EntryView view = newView(acceptingService(), store);
        setValidDraft(view);

        pressBillSave(view);

        assertNull(store.draft);
        assertEquals(1, store.clearCalls.get());
        assertFalse(onEventDispatchThread(view::hasPendingDraft));
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 0).getText()));
        assertEquals("2026-11-19", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(view, 1).getText()));
    }

    @Test
    void successfulBillCommitWithFailedDraftCleanupCannotBeRepeated() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = draft("saved before submit");
        store.clearFailure = storageFailure("cannot delete draft");
        AtomicInteger submitCalls = new AtomicInteger();
        EntryService countingService = draft -> {
            submitCalls.incrementAndGet();
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        EntryView view = newView(countingService, store);
        setValidDraft(view);

        pressBillSave(view);

        assertEquals(1, submitCalls.get());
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
    void duplicateBillClickDuringCommitSubmitsOnlyOnceAndDisablesAllInputs() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger submitCalls = new AtomicInteger();
        EntryService blockingService = draft -> {
            submitCalls.incrementAndGet();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release submission");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("submission interrupted", exception);
            }
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        EntryView view = newView(blockingService, null);
        setValidDraft(view);

        onEventDispatchThread(() -> {
            EntryViewTestSupport.saveButton(view).doClick();
            EntryViewTestSupport.saveButton(view).doClick();
            return null;
        });
        assertTrue(onEventDispatchThread(view::isSubmitting));
        assertFalse(onEventDispatchThread(view::isSaveEnabled));
        assertFalse(onEventDispatchThread(() -> EntryViewTestSupport.textField(view, 0).isEnabled()));
        assertFalse(onEventDispatchThread(() -> EntryViewTestSupport.checkBox(view, "收入").isEnabled()));
        release.countDown();
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        assertEquals(1, submitCalls.get());
    }

    @Test
    void billSubmitUsesSelectedIncomeType() {
        AtomicReference<EntryDraft> submitted = new AtomicReference<>();
        EntryService capturingService = draft -> {
            submitted.set(draft);
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        EntryView view = newView(capturingService, null);
        setValidDraft(view);
        onEventDispatchThread(() -> {
            EntryViewTestSupport.checkBox(view, "收入").doClick();
            return null;
        });

        pressBillSave(view);

        assertEquals(BillType.INCOME, submitted.get().type());
    }

    @Test
    void restoredDraftSubmissionIdIsReusedForSubmit() {
        UUID submissionId = UUID.randomUUID();
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryDraft(submissionId, BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "lunch", UUID.randomUUID(), java.util.List.of(), "CASH", "note");
        AtomicReference<EntryDraft> submitted = new AtomicReference<>();
        EntryService capturingService = draft -> {
            submitted.set(draft);
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        EntryView view = newView(capturingService, store);
        onEventDispatchThread(() -> {
            view.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !onEventDispatchThread(view::isBusy));

        pressBillSave(view);

        assertEquals(submissionId, submitted.get().submissionId());
    }

    @Test
    void changingOnlyBillTypeMarksFormDirty() {
        EntryView view = newView(acceptingService(), null);

        assertFalse(onEventDispatchThread(view::hasDirtyDraft));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.checkBox(view, "收入").doClick();
            return null;
        });

        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
    }

    @Test
    void saveWithoutConfiguredDraftStorageIsNotReportedAsSuccess() {
        EntryView view = newView(acceptingService(), null);
        setValidDraft(view);
        AtomicReference<Boolean> completion = new AtomicReference<>();

        onEventDispatchThread(() -> {
            view.saveDraft(completion::set);
            return null;
        });

        assertEquals(Boolean.FALSE, completion.get());
        assertTrue(onEventDispatchThread(view::hasDirtyDraft));
    }

    private static EntryView newView(EntryService service, InMemoryDraftStore store) {
        EntryDraftService draftService = store == null ? null : new EntryDraftService(store);
        return onEventDispatchThread(() -> new EntryView(FIXED_CLOCK, service, draftService));
    }

    private static EntryService acceptingService() {
        return draft -> new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
    }

    private static EntryDraft draft(String note) {
        return new EntryDraft(BillType.EXPENSE, "12.30", "2026-11-19",
                "08:30:00", "校园午餐", "CASH", note);
    }

    private static StorageException storageFailure(String message) {
        return new StorageException(StorageException.StorageFailure.WRITE_FAILED, message);
    }

    private static void setValidDraft(EntryView view) {
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(view);
            return null;
        });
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
        private final AtomicInteger saveCalls = new AtomicInteger();
        private final AtomicInteger clearCalls = new AtomicInteger();

        @Override
        public Optional<EntryDraft> load() {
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
}
