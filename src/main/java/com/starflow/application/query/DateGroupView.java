package com.starflow.application.query;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public record DateGroupView(LocalDate date, List<BillView> bills, long expenseCent) {
    public DateGroupView {
        Objects.requireNonNull(date, "date");
        bills = List.copyOf(Objects.requireNonNull(bills, "bills"));
        if (expenseCent < 0) {
            throw new IllegalArgumentException("expenseCent 不能为负数。");
        }
    }
}
