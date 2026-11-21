package com.starflow.ui;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.support.DomainFixtures;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.persistence.StorageException;
import com.starflow.ui.entry.EntryView;
import com.starflow.ui.entry.EntryViewTestSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryNavigationControllerTest {
    @Test
    void continueEditingKeepsDraft() {
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 2);

        assertFalse(onEventDispatchThread(controller::confirmLeaveDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void keepingDraftLeavesAndKeepsDraft() {
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void invalidDraftCanStillBeKeptForEditing() {
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK));
        EntryViewTestSupport.setAmount(entryView, "0");
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void discardClearsDraftAndLeaves() {
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 1);

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
        assertFalse(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void discardRemovesPersistedDraftBeforeLeaving() {
        RecordingDraftStore store = new RecordingDraftStore();
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK, draft -> {
                    throw new AssertionError("must not submit a bill");
                }, store));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 1);

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
        assertEquals(1, store.clearCalls);
        assertFalse(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void discardFailsAndBlocksLeavingWhenStoreCannotClear() {
        RecordingDraftStore store = new RecordingDraftStore();
        store.failClear = true;
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK, draft -> {
                    throw new AssertionError("must not submit a bill");
                }, store));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 1);

        assertFalse(onEventDispatchThread(controller::confirmLeaveDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
    }

    @Test
    void cleanPageLeavesWithoutPrompt() {
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK));
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> {
            throw new AssertionError("clean page must not prompt");
        });

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
    }

    @Test
    void keepingDraftWritesItToStore() {
        RecordingDraftStore store = new RecordingDraftStore();
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK, draft -> {
                    throw new AssertionError("must not submit a bill");
                }, store));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertTrue(onEventDispatchThread(controller::confirmLeaveDraft));
        assertEquals(1, store.saved.size());
        assertEquals("12.30", store.saved.get(0).amount());
    }

    @Test
    void keepingDraftFailsAndBlocksLeavingWhenStoreFails() {
        EntryDraftStore failingStore = new EntryDraftStore() {
            @Override
            public EntryService.EntryDraft load() {
                return null;
            }

            @Override
            public void save(EntryService.EntryDraft draft) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "磁盘不可写。");
            }

            @Override
            public void clear() {
            }
        };
        EntryView entryView = onEventDispatchThread(
                () -> new EntryView(DomainFixtures.CLOCK, draft -> {
                    throw new AssertionError("must not submit a bill");
                }, failingStore));
        EntryViewTestSupport.setValidDraft(entryView);
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertFalse(onEventDispatchThread(controller::confirmLeaveDraft));
        assertTrue(onEventDispatchThread(entryView::hasDirtyDraft));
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

    private static final class RecordingDraftStore implements EntryDraftStore {
        private final List<EntryService.EntryDraft> saved = new ArrayList<>();
        private int clearCalls;
        private boolean failClear;

        @Override
        public EntryService.EntryDraft load() {
            return null;
        }

        @Override
        public void save(EntryService.EntryDraft draft) {
            saved.add(draft);
        }

        @Override
        public void clear() {
            clearCalls++;
            if (failClear) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "草稿文件不可删除。");
            }
        }
    }
}
