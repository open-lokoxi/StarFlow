package com.starflow.application.metadata;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 分类删除确认所需的引用摘要。 */
public record CategoryUsage(
        UUID categoryId,
        String categoryName,
        boolean referencedAsDefaultIncome,
        boolean referencedAsDefaultExpense,
        List<ReferenceBillView> bills) {

    public CategoryUsage {
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(categoryName, "categoryName");
        bills = immutableBills(bills);
    }

    public int referencedBillCount() {
        return bills.size();
    }

    private static List<ReferenceBillView> immutableBills(List<ReferenceBillView> values) {
        if (values == null) {
            throw new IllegalArgumentException("bills 不能为空。");
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("bills 不能包含 null。");
        }
        return List.copyOf(values);
    }
}
