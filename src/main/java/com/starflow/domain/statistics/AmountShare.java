package com.starflow.domain.statistics;

import com.starflow.domain.DomainValidationException;

/**
 * 日占比的分子与分母，两者都以分保存，只有绘制需要时才通过 {@link #ratio()} 转 double。
 * 分母为 0 时返回 0.0，避免 NaN 与 Infinity；领域层不做 [0,1] 截断，
 * 由绘图层对微小浮点误差做最终限制。
 */
public record AmountShare(long numeratorCent, long denominatorCent) {

    public AmountShare {
        if (numeratorCent < 0) {
            throw new DomainValidationException("numeratorCent", "日占比的分子不能为负数。");
        }
        if (denominatorCent < 0) {
            throw new DomainValidationException("denominatorCent", "日占比的分母不能为负数。");
        }
    }

    public static AmountShare zero() {
        return new AmountShare(0, 0);
    }

    /**
     * 分母为 0 时返回 0.0；其他情况返回精确比值的 double 近似。
     */
    public double ratio() {
        if (denominatorCent == 0) {
            return 0.0;
        }
        return (double) numeratorCent / (double) denominatorCent;
    }

    public boolean hasZeroDenominator() {
        return denominatorCent == 0;
    }
}
