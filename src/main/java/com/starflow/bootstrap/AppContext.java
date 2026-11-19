package com.starflow.bootstrap;

import java.time.Clock;
import java.util.Objects;

import com.starflow.domain.model.AppSnapshot;

public record AppContext(AppSnapshot snapshot, Clock clock) {
    public AppContext {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(clock, "clock");
    }
}
