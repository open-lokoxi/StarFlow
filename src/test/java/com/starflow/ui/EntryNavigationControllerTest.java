package com.starflow.ui;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.support.DomainFixtures;
import com.starflow.domain.enums.BillType;
import com.starflow.ui.entry.EntryView;
import com.starflow.ui.entry.EntryViewTestSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntryNavigationControllerTest {
    @Test
    void cleanFormLeavesWithoutPrompt() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(DomainFixtures.CLOCK));
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> {
            throw new AssertionError("clean form must not prompt");
        });

        assertEquals(EntryNavigationController.LeaveDecision.PROCEED,
                onEventDispatchThread(controller::requestLeave));
    }

    @Test
    void saveChoiceIsReturnedForAsynchronousSave() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(DomainFixtures.CLOCK));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertEquals(EntryNavigationController.LeaveDecision.SAVE,
                onEventDispatchThread(controller::requestLeave));
    }

    @Test
    void noSaveChoiceIsReturnedForAsynchronousDiscard() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(DomainFixtures.CLOCK));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 1);

        assertEquals(EntryNavigationController.LeaveDecision.DISCARD,
                onEventDispatchThread(controller::requestLeave));
    }

    @Test
    void closingPromptCancelsLeaving() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(DomainFixtures.CLOCK));
        onEventDispatchThread(() -> {
            EntryViewTestSupport.setValidDraft(entryView);
            return null;
        });
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> -1);

        assertEquals(EntryNavigationController.LeaveDecision.CANCEL,
                onEventDispatchThread(controller::requestLeave));
    }

    @Test
    void restoredEmptyDraftStillRequiresAnExplicitChoice() throws Exception {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(DomainFixtures.CLOCK,
                draft -> {
                    throw new AssertionError("bill service must not run");
                }, withEmptyDraft()));
        onEventDispatchThread(() -> {
            entryView.loadPersistedDraft();
            return null;
        });
        waitUntil(() -> !entryView.isBusy());
        EntryNavigationController controller = new EntryNavigationController(entryView, () -> 0);

        assertEquals(EntryNavigationController.LeaveDecision.SAVE,
                onEventDispatchThread(controller::requestLeave));
    }

    private static void waitUntil(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (condition.call()) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Timed out waiting for condition");
    }

    private static EntryDraftService withEmptyDraft() {
        return new EntryDraftService(new EntryDraftStore() {
            @Override
            public java.util.Optional<EntryDraft> load() {
                return java.util.Optional.of(new EntryDraft(BillType.EXPENSE,
                        "", "", "", "", "", ""));
            }

            @Override
            public void save(EntryDraft draft) {
            }

            @Override
            public void clear() {
            }
        });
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
}
