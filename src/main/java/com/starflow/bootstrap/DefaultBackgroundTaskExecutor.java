package com.starflow.bootstrap;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

/** 只读/写入任务分离的统一执行器；所有回调切回 EDT。 */
public final class DefaultBackgroundTaskExecutor implements BackgroundTaskExecutor {
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final AtomicInteger pendingWrites = new AtomicInteger();
    private volatile boolean shuttingDown;

    public DefaultBackgroundTaskExecutor() {
        reads = Executors.newFixedThreadPool(2, daemonFactory("starflow-read"));
        writes = Executors.newSingleThreadExecutor(daemonFactory("starflow-write"));
    }

    @Override
    public <T> void submitRead(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt) {
        submit(reads, task, onSuccessEdt, onErrorEdt, false);
    }

    @Override
    public <T> void submitWrite(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt) {
        if (shuttingDown) {
            throw new RejectedExecutionException("应用正在退出，不再接受写入任务。");
        }
        pendingWrites.incrementAndGet();
        try {
            submit(writes, task, onSuccessEdt, onErrorEdt, true);
        } catch (RejectedExecutionException exception) {
            pendingWrites.decrementAndGet();
            throw exception;
        }
    }

    @Override
    public boolean hasPendingWrites() {
        return pendingWrites.get() > 0;
    }

    @Override
    public boolean awaitWritesAndShutdown(Duration timeout) {
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 不能为负数。");
        }
        shuttingDown = true;
        reads.shutdown();
        writes.shutdown();
        try {
            long deadline = System.nanoTime() + timeout.toNanos();
            boolean readsDone = reads.awaitTermination(timeout.toNanos(), TimeUnit.NANOSECONDS);
            long remaining = Math.max(0L, deadline - System.nanoTime());
            boolean writesDone = writes.awaitTermination(remaining, TimeUnit.NANOSECONDS);
            return readsDone && writesDone && pendingWrites.get() == 0;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private <T> void submit(ExecutorService executor, Callable<T> task, Consumer<T> onSuccessEdt,
                            Consumer<Throwable> onErrorEdt, boolean write) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(onSuccessEdt, "onSuccessEdt");
        Objects.requireNonNull(onErrorEdt, "onErrorEdt");
        executor.execute(() -> {
            try {
                T result = task.call();
                SwingUtilities.invokeLater(() -> onSuccessEdt.accept(result));
            } catch (Throwable error) {
                SwingUtilities.invokeLater(() -> onErrorEdt.accept(error));
            } finally {
                if (write) {
                    pendingWrites.decrementAndGet();
                }
            }
        });
    }

    private static java.util.concurrent.ThreadFactory daemonFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
