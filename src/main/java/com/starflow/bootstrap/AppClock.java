package com.starflow.bootstrap;

import java.time.Clock;
import java.time.ZoneId;

public final class AppClock {
    private AppClock() {
    }

    public static Clock systemDefault() {
        return Clock.system(ZoneId.systemDefault());
    }
}
