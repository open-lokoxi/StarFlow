package com.starflow.domain.statistics;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.CalendarMetric;

/**
 * 统计金额的公共运算：日历指标取值与结余。全部使用精确 long 运算，
 * 聚合前后都不转 double，溢出立即失败而不是给出错误数字。
 */
public final class StatisticsAmounts {

    private StatisticsAmounts() {
    }

    /**
     * 按日历指标取金额：TOTAL 是收入加支出，不是净结余。
     */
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

    /**
     * 周期结余可以为负，允许的收入/支出本身仍必须非负。
     */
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
