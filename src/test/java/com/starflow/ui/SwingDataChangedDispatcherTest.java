package com.starflow.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.commit.DataChanged;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SwingDataChangedDispatcherTest {
    @Test
    void defaultDispatchRunsCallbackOnEventDispatchThread() throws Exception {
        AtomicBoolean callbackOnEventDispatchThread = new AtomicBoolean();
        SwingDataChangedDispatcher dispatcher = new SwingDataChangedDispatcher(
                event -> callbackOnEventDispatchThread.set(SwingUtilities.isEventDispatchThread()));

        dispatcher.onDataChanged(eventAtRevision(1));
        SwingUtilities.invokeAndWait(() -> { });

        assertTrue(callbackOnEventDispatchThread.get());
    }

    @Test
    void queuesEventUntilDispatchExecutes() {
        List<Runnable> queued = new ArrayList<>();
        AtomicReference<DataChanged> received = new AtomicReference<>();
        SwingDataChangedDispatcher dispatcher = new SwingDataChangedDispatcher(
                received::set, queued::add);
        DataChanged event = eventAtRevision(1);

        dispatcher.onDataChanged(event);

        assertNull(received.get());
        queued.getFirst().run();
        assertSame(event, received.get());
    }

    @Test
    void discardsQueuedEventAfterDisposal() {
        List<Runnable> queued = new ArrayList<>();
        List<DataChanged> received = new ArrayList<>();
        SwingDataChangedDispatcher dispatcher = new SwingDataChangedDispatcher(
                received::add, queued::add);

        dispatcher.onDataChanged(eventAtRevision(1));
        dispatcher.dispose();
        queued.getFirst().run();

        assertTrue(received.isEmpty());
    }

    @Test
    void ignoresEventsNotifiedAfterDisposal() {
        List<Runnable> queued = new ArrayList<>();
        SwingDataChangedDispatcher dispatcher = new SwingDataChangedDispatcher(
                event -> { }, queued::add);
        dispatcher.dispose();

        dispatcher.onDataChanged(eventAtRevision(1));

        assertTrue(queued.isEmpty());
    }

    private static DataChanged eventAtRevision(long revision) {
        AppData data = DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings());
        AppSnapshot snapshot = new AppSnapshot(revision, data, DomainFixtures.CLOCK);
        return new DataChanged(revision - 1, revision, snapshot);
    }
}
