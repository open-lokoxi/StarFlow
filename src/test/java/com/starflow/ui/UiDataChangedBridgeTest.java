package com.starflow.ui;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.commit.DataChanged;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiDataChangedBridgeTest {
    @Test
    void marshalsNotificationsToEdtAndKeepsNewestRevision() {
        AtomicReference<AppSnapshot> installed = new AtomicReference<>();
        AtomicBoolean installedOnEdt = new AtomicBoolean();
        UiDataChangedBridge bridge = new UiDataChangedBridge(snapshot -> {
            installed.set(snapshot);
            installedOnEdt.set(SwingUtilities.isEventDispatchThread());
        });
        AppSnapshot revisionOne = snapshot(1);
        AppSnapshot revisionTwo = snapshot(2);

        bridge.onDataChanged(new DataChanged(0, 1, revisionOne));
        waitUntil(() -> installed.get() != null);
        bridge.onDataChanged(new DataChanged(1, 2, revisionTwo));
        bridge.onDataChanged(new DataChanged(0, 1, revisionOne));
        waitUntil(() -> installed.get() != null && installed.get().revision() == 2);

        assertEquals(2, installed.get().revision());
        assertTrue(installedOnEdt.get());
        assertEquals(2, bridge.installedRevision());
    }

    @Test
    void requestSequenceRejectsSupersededAndOlderRevisionResults() throws Exception {
        UiDataChangedBridge bridge = new UiDataChangedBridge(ignored -> { });
        long first = bridge.beginRequest();
        long second = bridge.beginRequest();

        assertTrue(onEdt(() -> bridge.acceptsResult(second, 0)));
        assertFalse(onEdt(() -> bridge.acceptsResult(first, 0)));

        bridge.onDataChanged(new DataChanged(0, 3, snapshot(3)));
        waitUntil(() -> bridge.installedRevision() == 3);

        assertFalse(onEdt(() -> bridge.acceptsResult(second, 2)));
        assertTrue(onEdt(() -> bridge.acceptsResult(second, 3)));
    }

    private static AppSnapshot snapshot(long revision) {
        return new AppSnapshot(revision,
                DomainFixtures.appData(DomainFixtures.category(), List.of(), List.of(),
                        List.of(), DomainFixtures.settings()),
                DomainFixtures.CLOCK);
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

    private static <T> T onEdt(Callable<T> task) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(task.call());
            } catch (Throwable throwable) {
                failure.set(throwable);
            }
        });
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
