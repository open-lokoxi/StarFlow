package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import com.starflow.domain.DomainValidationException;

/**
 * 左闭右开的日期范围：包含 startInclusive，不包含 endExclusive。
 * 统计周期、图表选区与账单筛选统一使用该语义，避免各页面自行拼接边界。
 */
public record DateRange(LocalDate startInclusive, LocalDate endExclusive) {

    public DateRange {
        Objects.requireNonNull(startInclusive, "startInclusive");
        Objects.requireNonNull(endExclusive, "endExclusive");
        if (!startInclusive.isBefore(endExclusive)) {
            throw new DomainValidationException("endExclusive", "日期范围的结束必须晚于开始。");
        }
    }

    /**
     * 判断某一天是否落在范围内：起始日包含，结束日不包含。
     */
    public boolean contains(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return !date.isBefore(startInclusive) && date.isBefore(endExclusive);
    }

    /**
     * 范围内的自然日数量，用于展示周期天数或校验分桶覆盖情况。
     */
    public long dayCount() {
        return ChronoUnit.DAYS.between(startInclusive, endExclusive);
    }
}
