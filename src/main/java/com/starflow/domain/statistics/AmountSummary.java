package com.starflow.domain.statistics;

/** 收入、支出与真实结余，全部以分保存。 */
public record AmountSummary(long incomeCent, long expenseCent, long balanceCent) {
    public static AmountSummary of(long incomeCent, long expenseCent) {
        return new AmountSummary(incomeCent, expenseCent, Math.subtractExact(incomeCent, expenseCent));
    }
}
