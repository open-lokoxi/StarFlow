package com.starflow.domain.statistics;

import java.util.Objects;

import com.starflow.domain.enums.CalendarMetric;

/**
 * 一个周期桶的收入/支出聚合，用于绘制一根柱以及计算日占比的分母。
 */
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
