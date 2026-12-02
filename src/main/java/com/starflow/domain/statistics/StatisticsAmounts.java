package com.starflow.domain.statistics;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.CalendarMetric;

/** 统计金额的公共精确运算。 */
public final class StatisticsAmounts {
    private StatisticsAmounts() {
    }

    public static long metricValue(long incomeCent, long expenseCent, CalendarMetric metric) {
        if (metric == null) {
            throw new DomainValidationException("metric", "日历指标不能为空。");
        }
        requireNonNegative(incomeCent, "incomeCent");
        requireNonNegative(expenseCent, "expenseCent");
        return switch (metric) {
            case INCOME -> incomeCent;
            case EXPENSE -> expenseCent;
            case TOTAL -> Math.addExact(incomeCent, expenseCent);
        };
    }

    public static long balance(long incomeCent, long expenseCent) {
        requireNonNegative(incomeCent, "incomeCent");
        requireNonNegative(expenseCent, "expenseCent");
        return Math.subtractExact(incomeCent, expenseCent);
    }

    static void requireNonNegative(long value, String field) {
        if (value < 0) {
            throw new DomainValidationException(field, field + " 不能为负数。");
        }
    }
}
