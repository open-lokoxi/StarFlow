package com.starflow.ui.entry;

import java.awt.CardLayout;
import java.lang.reflect.InvocationTargetException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.entry.EntryService;
import com.starflow.application.entry.EntryDraftStore;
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
    void keepsDraftWhenPageIsSwitchedAwayAndBack() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(FIXED_CLOCK));
        JTextField amountField = onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0));
        JTextField dateField = onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 1));
        JTextField timeField = onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 2));
        JTextField purposeField = onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 3));
        JTextField paymentField = onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 4));
        JTextArea noteArea = onEventDispatchThread(
                () -> EntryViewTestSupport.textArea(entryView));
        onEventDispatchThread(() -> {
            amountField.setText("12.30");
            dateField.setText("2026-11-19");
            timeField.setText("08:30:00");
            purposeField.setText("校园午餐");
            paymentField.setText("CASH");
            noteArea.setText("测试备注");
            return null;
        });

        JPanel pages = new JPanel(new CardLayout());
        pages.add(entryView, "ENTRY");
        pages.add(new JPanel(), "BILLS");
        onEventDispatchThread(() -> {
            CardLayout layout = (CardLayout) pages.getLayout();
            layout.show(pages, "BILLS");
            layout.show(pages, "ENTRY");
            return null;
        });

        assertEquals("12.30", onEventDispatchThread(amountField::getText));
        assertEquals("2026-11-19", onEventDispatchThread(dateField::getText));
        assertEquals("08:30:00", onEventDispatchThread(timeField::getText));
        assertEquals("校园午餐", onEventDispatchThread(purposeField::getText));
        assertEquals("CASH", onEventDispatchThread(paymentField::getText));
        assertEquals("测试备注", onEventDispatchThread(noteArea::getText));
    }

    @Test
    void keepsDraftWhenServiceRejectsSubmission() {
        EntryService rejectingService = draft -> Result.Failure.of(
                ErrorCode.STORAGE_WRITE_FAILED, "账本保存失败。");
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, rejectingService));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });

        pressSave(entryView);

        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0).getText()));
        assertTrue(onEventDispatchThread(entryView::isSaveEnabled));
    }

    @Test
    void clearsDraftOnlyAfterSuccessfulSubmission() {
        EntryService acceptingService = draft -> new Result.Success<>(
                new EntryService.EntrySubmission("bill-1"));
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, acceptingService));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });

        pressSave(entryView);

        assertFalse(onEventDispatchThread(entryView::hasDirtyDraft));
        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0).getText()));
        assertEquals("2026-11-19", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 1).getText()));
    }

    @Test
    void removesPersistedDraftAfterSuccessfulSubmission() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryService.EntryDraft(BillType.EXPENSE, "12.30",
                "2026-11-19", "08:30:00", "校园午餐", "CASH", "测试备注");
        EntryService acceptingService = draft -> new Result.Success<>(
                new EntryService.EntrySubmission("bill-1"));
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, acceptingService, store));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });

        pressSave(entryView);
        waitUntil(() -> store.clearCalls == 1);
        assertNull(store.draft);
    }

    @Test
    void keepsPersistedDraftWhenSubmissionFails() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        EntryService rejectingService = draft -> Result.Failure.of(
                ErrorCode.STORAGE_WRITE_FAILED, "账本保存失败。");
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, rejectingService, store));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });

        pressSave(entryView);

        assertEquals(0, store.clearCalls);
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void keepsDraftWhenUserChoosesToKeepIt() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(FIXED_CLOCK));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setAmount(entryView, "12.30");
            return null;
        });

        assertTrue(onEventDispatchThread(entryView::keepDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
        assertEquals("12.30", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0).getText()));
    }

    @Test
    void submitsSelectedIncomeTypeToService() {
        AtomicReference<EntryService.EntryDraft> submitted = new AtomicReference<>();
        EntryService capturingService = draft -> {
            submitted.set(draft);
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, capturingService));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            EntryViewTestSupport.checkBox(entryView, "收入").doClick();
            return null;
        });

        pressSave(entryView);

        assertEquals(BillType.INCOME, submitted.get().type());
    }

    @Test
    void changingOnlyIncomeTypeMarksDraftDirty() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(FIXED_CLOCK));

        assertFalse(onEventDispatchThread(entryView::hasDirtyDraft));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.checkBox(entryView, "收入").doClick();
            return null;
        });

        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void restoresPersistedDraftOnStartup() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.draft = new EntryService.EntryDraft(BillType.INCOME, "88.00", "2026-11-19",
                "09:10:11", "退款", "ALIPAY", "已保存");
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, draft -> new Result.Success<>(
                        new EntryService.EntrySubmission("bill-1")), store));

        onEventDispatchThread(() -> {
            entryView.loadPersistedDraft();
            return null;
        });

        assertEquals("88.00", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0).getText()));
        assertEquals("09:10:11", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 2).getText()));
        assertTrue(onEventDispatchThread(
                () -> EntryViewTestSupport.checkBox(entryView, "收入").isSelected()));
    }

    @Test
    void keepsPageEmptyAndShowsErrorWhenPersistedDraftIsCorrupt() {
        InMemoryDraftStore store = new InMemoryDraftStore();
        store.loadFailure = new com.starflow.application.persistence.StorageException(
                com.starflow.application.persistence.StorageException.StorageFailure.INVALID_DATA,
                "草稿文件无效。");
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(FIXED_CLOCK, draft -> new Result.Success<>(
                        new EntryService.EntrySubmission("bill-1")), store));

        onEventDispatchThread(() -> {
            entryView.loadPersistedDraft();
            return null;
        });

        assertEquals("", onEventDispatchThread(
                () -> EntryViewTestSupport.textField(entryView, 0).getText()));
        assertFalse(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void blocksDuplicateSubmissionWhileSaving() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Integer> calls = new AtomicReference<>(0);
        EntryService slowService = draft -> {
            calls.set(calls.get() + 1);
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return new Result.Success<>(new EntryService.EntrySubmission("bill-1"));
        };
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            EntryView entryView = onEventDispatchThread(
                    () -> new EntryView(FIXED_CLOCK, slowService, null, executor));
            onEventDispatchThread(() -> {
                EntryViewTestSupport.setValidDraft(entryView);
                return null;
            });

            onEventDispatchThread(() -> {
                EntryViewTestSupport.saveButton(entryView).doClick();
                return null;
            });
            assertTrue(onEventDispatchThread(entryView::isSubmitting));
            assertFalse(onEventDispatchThread(entryView::isSaveEnabled));
            release.countDown();
            waitUntil(() -> !entryView.isSubmitting());
            assertEquals(1, calls.get());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private static void pressSave(EntryView entryView) {
        onEventDispatchThread(() -> {
            EntryViewTestSupport.saveButton(entryView).doClick();
            return null;
        });
        waitUntil(() -> !entryView.isSubmitting());
    }

    private static void waitUntil(Callable<Boolean> condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(evaluate(condition))) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Timed out waiting for condition");
    }

    private static Boolean evaluate(Callable<Boolean> condition) {
        try {
            return condition.call();
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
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
        private EntryService.EntryDraft draft;
        private RuntimeException loadFailure;
        private int clearCalls;

        @Override
        public EntryService.EntryDraft load() {
            if (loadFailure != null) {
                throw loadFailure;
            }
            return draft;
        }

        @Override
        public void save(EntryService.EntryDraft draft) {
            this.draft = draft;
        }

        @Override
        public void clear() {
            clearCalls++;
            draft = null;
        }
    }
}
