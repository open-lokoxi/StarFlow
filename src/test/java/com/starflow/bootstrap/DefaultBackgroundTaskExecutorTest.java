package com.starflow.bootstrap;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultBackgroundTaskExecutorTest {
    @Test
    void writeTaskRunsAndCallbackReturnsToEdt() throws Exception {
        DefaultBackgroundTaskExecutor executor = new DefaultBackgroundTaskExecutor();
        CountDownLatch callback = new CountDownLatch(1);
        AtomicReference<Boolean> onEdt = new AtomicReference<>();

        executor.submitWrite(() -> 42, value -> {
            onEdt.set(javax.swing.SwingUtilities.isEventDispatchThread());
            assertEquals(42, value);
            callback.countDown();
        }, error -> callback.countDown());

        assertTrue(callback.await(5, TimeUnit.SECONDS));
        assertTrue(onEdt.get());
        assertTrue(executor.awaitWritesAndShutdown(Duration.ofSeconds(5)));
    }

    @Test
    void shutdownWaitsForInFlightWriteBeforeReturning() throws Exception {
        DefaultBackgroundTaskExecutor executor = new DefaultBackgroundTaskExecutor();
        CountDownLatch release = new CountDownLatch(1);
        executor.submitWrite(() -> {
            release.await(5, TimeUnit.SECONDS);
            return null;
        }, ignored -> { }, ignored -> { });
        java.util.concurrent.CompletableFuture<Boolean> stopped = java.util.concurrent.CompletableFuture
                .supplyAsync(() -> executor.awaitWritesAndShutdown(Duration.ofSeconds(5)));
        Thread.sleep(100);
        assertFalse(stopped.isDone());
        release.countDown();
        assertTrue(stopped.get(5, TimeUnit.SECONDS));
    }

    @Test
    void reportsPendingWriteUntilTaskCompletes() throws Exception {
        DefaultBackgroundTaskExecutor executor = new DefaultBackgroundTaskExecutor();
        CountDownLatch release = new CountDownLatch(1);
        executor.submitWrite(() -> {
            release.await(5, TimeUnit.SECONDS);
            return null;
        }, ignored -> { }, ignored -> { });

        assertTrue(executor.hasPendingWrites());
        release.countDown();
        assertTrue(executor.awaitWritesAndShutdown(Duration.ofSeconds(5)));
        assertFalse(executor.hasPendingWrites());
    }
}
