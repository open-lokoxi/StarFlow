package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.enums.CalendarMetric;

/**
 * 某个自然日的收入/支出聚合。全年日历的强度与日占比都从它读取，
 * 聚合结果不写回 AppData。
 */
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
