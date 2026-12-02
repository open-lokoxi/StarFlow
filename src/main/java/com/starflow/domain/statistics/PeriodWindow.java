package com.starflow.domain.statistics;

import java.util.List;
import java.util.Objects;

public record PeriodWindow(
        ChartGranularity mode,
        DateRange rawRange,
        DateRange clippedRange,
        String title,
        String navLabel,
        boolean canStepPrev,
        boolean canStepNext,
        List<PeriodBucket> buckets) {
    public PeriodWindow {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(rawRange, "rawRange");
        Objects.requireNonNull(clippedRange, "clippedRange");
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title 不能为空。");
        }
        if (navLabel == null || navLabel.isBlank()) {
            throw new IllegalArgumentException("navLabel 不能为空。");
        }
        buckets = List.copyOf(Objects.requireNonNull(buckets, "buckets"));
    }
}
