package com.starflow.domain.statistics;

import java.util.Objects;

import com.starflow.domain.DomainValidationException;

/**
 * 一根周期柱对应的时间区间。key 是稳定的机器标识（桶起始日的 ISO 字符串），
 * label 是可以直接绘制的短文本；两者都由 {@link PeriodBuckets} 统一生成。
 */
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
