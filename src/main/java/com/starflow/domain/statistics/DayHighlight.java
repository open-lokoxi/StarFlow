package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.DomainValidationException;

/**
 * 选中某一天时，该日在所属周期桶内的收入/支出占比。
 * 收入和支出分别计算，不使用净结余或记录数量当分母。
 */
public record DayHighlight(LocalDate date, int bucketIndex, AmountShare income, AmountShare expense) {

    public DayHighlight {
        Objects.requireNonNull(date, "date");
        if (bucketIndex < 0) {
            throw new DomainValidationException("bucketIndex", "日占比的桶下标不能为负数。");
        }
        Objects.requireNonNull(income, "income");
        Objects.requireNonNull(expense, "expense");
    }
}
