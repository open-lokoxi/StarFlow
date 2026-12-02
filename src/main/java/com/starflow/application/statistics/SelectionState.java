package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.statistics.DateRange;

public sealed interface SelectionState {
    record None() implements SelectionState {
    }

    record Bar(String bucketKey, DateRange range) implements SelectionState {
        public Bar {
            if (bucketKey == null || bucketKey.isBlank()) {
                throw new IllegalArgumentException("bucketKey 不能为空。");
            }
            Objects.requireNonNull(range, "range");
        }
    }

    record Day(LocalDate date) implements SelectionState {
        public Day {
            Objects.requireNonNull(date, "date");
        }
    }

    static SelectionState none() {
        return new None();
    }
}
