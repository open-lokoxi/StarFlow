package com.starflow.domain.enums;

public enum CategoryScope {
    INCOME,
    EXPENSE,
    BOTH;

    public boolean supports(BillType billType) {
        return switch (this) {
            case INCOME -> billType == BillType.INCOME;
            case EXPENSE -> billType == BillType.EXPENSE;
            case BOTH -> true;
        };
    }
}
