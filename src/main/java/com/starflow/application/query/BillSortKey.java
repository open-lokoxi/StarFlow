package com.starflow.application.query;

public enum BillSortKey {
    OCCURRED_DESC,
    OCCURRED_ASC,
    CREATED_DESC,
    AMOUNT_DESC,
    AMOUNT_ASC;

    public boolean isFlatAmountSort() {
        return this == AMOUNT_DESC || this == AMOUNT_ASC;
    }
}
