package com.starflow.ui;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import com.starflow.application.commit.DataChanged;
import com.starflow.application.commit.DataChangedListener;
import com.starflow.domain.model.AppSnapshot;

/**
 * Bridges commit-thread notifications to the EDT and guards asynchronous UI reads
 * from installing results from an older revision or a superseded request.
 */
public final class UiDataChangedBridge implements DataChangedListener {
    private final Consumer<AppSnapshot> snapshotConsumer;
    private final AtomicLong installedRevision = new AtomicLong(-1);
    private final AtomicLong requestSequence = new AtomicLong();

    public UiDataChangedBridge(Consumer<AppSnapshot> snapshotConsumer) {
        this(snapshotConsumer, -1);
    }

    public UiDataChangedBridge(Consumer<AppSnapshot> snapshotConsumer, long initialRevision) {
        this.snapshotConsumer = Objects.requireNonNull(snapshotConsumer, "snapshotConsumer");
        if (initialRevision < 0) {
            installedRevision.set(-1);
        } else {
            installedRevision.set(initialRevision);
        }
    }

    @Override
    public void onDataChanged(DataChanged event) {
        Objects.requireNonNull(event, "event");
        if (event.newRevision() <= installedRevision.get()) {
            return;
        }
        SwingUtilities.invokeLater(() -> install(event));
    }

    /** Starts a UI read; only the newest request may install an asynchronous result. */
    public long beginRequest() {
        return requestSequence.incrementAndGet();
    }

    /**
     * Returns whether an asynchronous result still belongs to the newest request and
     * is not older than the snapshot currently installed in the UI.
     */
    public boolean acceptsResult(long requestId, long resultRevision) {
        return requestId == requestSequence.get()
                && resultRevision >= installedRevision.get();
    }

    public long installedRevision() {
        return installedRevision.get();
    }

    private void install(DataChanged event) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> install(event));
            return;
        }
        if (event.newRevision() <= installedRevision.get()) {
            return;
        }
        installedRevision.set(event.newRevision());
        snapshotConsumer.accept(event.snapshot());
    }
}
