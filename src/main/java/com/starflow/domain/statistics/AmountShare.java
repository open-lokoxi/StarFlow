package com.starflow.domain.statistics;

import com.starflow.domain.DomainValidationException;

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
