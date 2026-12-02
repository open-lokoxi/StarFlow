package com.starflow.domain.statistics;

import java.util.Objects;

import com.starflow.domain.DomainValidationException;

/** 一根周期柱的时间区间与稳定标识。 */
public record PeriodBucket(String key, DateRange range, String label) {
    public PeriodBucket {
        if (key == null || key.isBlank()) {
            throw new DomainValidationException("key", "周期桶的 key 不能为空。");
        }
        Objects.requireNonNull(range, "range");
        if (label == null || label.isBlank()) {
            throw new DomainValidationException("label", "周期桶的 label 不能为空。");
        }
    }
}
