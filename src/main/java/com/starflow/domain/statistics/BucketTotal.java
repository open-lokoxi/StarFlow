package com.starflow.domain.statistics;

import java.util.Objects;

import com.starflow.domain.enums.CalendarMetric;

public record BucketTotal(PeriodBucket bucket, long incomeCent, long expenseCent) {
    public BucketTotal {
        Objects.requireNonNull(bucket, "bucket");
        StatisticsAmounts.requireNonNegative(incomeCent, "incomeCent");
        StatisticsAmounts.requireNonNegative(expenseCent, "expenseCent");
    }

    public long metricValue(CalendarMetric metric) {
        return StatisticsAmounts.metricValue(incomeCent, expenseCent, metric);
    }
}
