package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.enums.CalendarMetric;

public record DailyTotal(LocalDate date, long incomeCent, long expenseCent) {
    public DailyTotal {
        Objects.requireNonNull(date, "date");
        StatisticsAmounts.requireNonNegative(incomeCent, "incomeCent");
        StatisticsAmounts.requireNonNegative(expenseCent, "expenseCent");
    }

    public long metricValue(CalendarMetric metric) {
        return StatisticsAmounts.metricValue(incomeCent, expenseCent, metric);
    }
}
