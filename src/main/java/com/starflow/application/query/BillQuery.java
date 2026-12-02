package com.starflow.application.query;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;

/** 账单页唯一公共筛选条件；双选收支规范化为空集。 */
public record BillQuery(
        Set<BillType> types,
        Set<UUID> categoryIds,
        Set<UUID> tagIds,
        String keyword,
        UUID importBatchId) {
    public BillQuery {
        Set<BillType> safeTypes = Set.copyOf(Objects.requireNonNull(types, "types"));
        if (safeTypes.size() == BillType.values().length) {
            safeTypes = Set.of();
        }
        types = safeTypes;
        categoryIds = Set.copyOf(Objects.requireNonNull(categoryIds, "categoryIds"));
        tagIds = Set.copyOf(Objects.requireNonNull(tagIds, "tagIds"));
        keyword = keyword == null ? "" : keyword.strip();
    }

    public static BillQuery none() {
        return new BillQuery(Set.of(), Set.of(), Set.of(), "", null);
    }

    public boolean isUnfiltered() {
        return types.isEmpty() && categoryIds.isEmpty() && tagIds.isEmpty()
                && keyword.isEmpty() && importBatchId == null;
    }

    public BillQuery withoutTypes() {
        return new BillQuery(Set.of(), categoryIds, tagIds, keyword, importBatchId);
    }

    public BillQuery withTypes(Set<BillType> nextTypes) {
        return new BillQuery(nextTypes, categoryIds, tagIds, keyword, importBatchId);
    }

    public CalendarMetric derivedCalendarMetric() {
        if (types.size() == 1) {
            return types.contains(BillType.INCOME) ? CalendarMetric.INCOME : CalendarMetric.EXPENSE;
        }
        return CalendarMetric.TOTAL;
    }
}
