package com.starflow.domain.statistics;

import java.util.Objects;

import com.starflow.domain.enums.ViewMode;

public enum ChartGranularity {
    YEAR,
    MONTH,
    WEEK,
    DAY;

    public static ChartGranularity from(ViewMode mode) {
        return switch (Objects.requireNonNull(mode, "mode")) {
            case YEAR -> YEAR;
            case MONTH -> MONTH;
            case WEEK -> WEEK;
        };
    }

    public static ChartGranularity autoForSpanDays(long spanDays) {
        if (spanDays <= 0) {
            throw new IllegalArgumentException("spanDays 必须大于 0。");
        }
        if (spanDays == 1) {
            return DAY;
        }
        if (spanDays <= 31) {
            return WEEK;
        }
        return spanDays <= 365 ? MONTH : YEAR;
    }
}
