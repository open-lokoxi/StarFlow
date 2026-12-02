package com.starflow.application.statistics;

import java.util.List;

import com.starflow.application.query.BillView;
import com.starflow.domain.statistics.AmountSummary;

public record EntryOverviewView(
        long snapshotRevision,
        int year,
        int month,
        AmountSummary currentMonthSummary,
        List<Long> monthlyExpenseCents12,
        List<BillView> recentBills) {
    public EntryOverviewView {
        monthlyExpenseCents12 = List.copyOf(monthlyExpenseCents12);
        if (monthlyExpenseCents12.size() != 12) {
            throw new IllegalArgumentException("monthlyExpenseCents12 必须恰好包含 12 个月。");
        }
        recentBills = List.copyOf(recentBills);
    }
}
