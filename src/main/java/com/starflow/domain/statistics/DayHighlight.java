package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.DomainValidationException;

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
