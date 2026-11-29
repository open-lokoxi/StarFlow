package com.starflow.ui;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import com.starflow.application.commit.DataChanged;
import com.starflow.application.commit.DataChangedListener;

/**
 * 将提交线程上的数据变更通知异步调度到 Swing 事件分发线程。
 */
final class SwingDataChangedDispatcher implements DataChangedListener {
    private final Consumer<DataChanged> callback;
    private final Consumer<Runnable> eventDispatch;
    private final AtomicBoolean active = new AtomicBoolean(true);

    SwingDataChangedDispatcher(Consumer<DataChanged> callback) {
        this(callback, SwingUtilities::invokeLater);
    }

    SwingDataChangedDispatcher(Consumer<DataChanged> callback, Consumer<Runnable> eventDispatch) {
        this.callback = Objects.requireNonNull(callback, "callback");
        this.eventDispatch = Objects.requireNonNull(eventDispatch, "eventDispatch");
    }

    @Override
    public void onDataChanged(DataChanged event) {
        Objects.requireNonNull(event, "event");
        if (!active.get()) {
            return;
        }
        eventDispatch.accept(() -> {
            if (active.get()) {
                callback.accept(event);
            }
        });
    }

    void dispose() {
        active.set(false);
    }
}
