package com.starflow.application.metadata;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 仅由停用分类或停用标签产生的引用问题汇总。 */
public record DisabledReferenceReport(
        List<ReferenceBillView> bills,
        Set<UUID> disabledCategoryIds,
        Set<UUID> disabledTagIds) {

    public DisabledReferenceReport {
        bills = immutableList(bills, "bills");
        disabledCategoryIds = immutableSet(disabledCategoryIds, "disabledCategoryIds");
        disabledTagIds = immutableSet(disabledTagIds, "disabledTagIds");
    }

    public boolean isEmpty() {
        return bills.isEmpty();
    }

    public int affectedBillCount() {
        return bills.size();
    }

    public int disabledCategoryCount() {
        return disabledCategoryIds.size();
    }

    public int disabledTagCount() {
        return disabledTagIds.size();
    }

    private static List<ReferenceBillView> immutableList(List<ReferenceBillView> values, String field) {
        if (values == null) {
            throw new IllegalArgumentException(field + " 不能为空。");
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(field + " 不能包含 null。");
        }
        return List.copyOf(values);
    }

    private static Set<UUID> immutableSet(Set<UUID> values, String field) {
        if (values == null) {
            throw new IllegalArgumentException(field + " 不能为空。");
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(field + " 不能包含 null。");
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(values));
    }
}
