package com.starflow.bootstrap;

import java.time.Clock;
import java.util.Objects;

import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;

public final class StarFlowApplication {
    private StarFlowApplication() {
    }

    public static AppContext start(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        AppData initialData = DefaultAppDataFactory.create(clock);
        AppSnapshot snapshot = new AppSnapshot(0, initialData, clock);
        return new AppContext(snapshot, clock);
    }
}
