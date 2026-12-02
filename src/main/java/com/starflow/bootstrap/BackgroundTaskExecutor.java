package com.starflow.bootstrap;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public interface BackgroundTaskExecutor {
    <T> void submitRead(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt);

    <T> void submitWrite(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt);

    boolean hasPendingWrites();

    boolean awaitWritesAndShutdown(Duration timeout);
}
