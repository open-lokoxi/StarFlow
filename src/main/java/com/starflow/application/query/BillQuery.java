package com.starflow.application.query;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.enums.BillType;

/**
 * 账单详细页的公共筛选条件。字段为 null 或空集合表示该维度不限制。
 * 维度之间取交集（AND），{@code tagIds} 内部取并集（OR）。
 */
public record BillQuery(
        BillType type,
        UUID categoryId,
        List<UUID> tagIds,
        String keyword,
        UUID importBatchId) {

    public BillQuery {
        tagIds = normalizeTagIds(tagIds);
        keyword = normalizeKeyword(keyword);
    }

    public static BillQuery none() {
        return new BillQuery(null, null, List.of(), null, null);
    }

    /**
     * 页面据此区分“当前周期无账单”和“筛选后无结果”。
     */
    public boolean isUnfiltered() {
        return type == null && categoryId == null && tagIds.isEmpty() && keyword == null
                && importBatchId == null;
    }

    private static List<UUID> normalizeTagIds(List<UUID> values) {
        if (values == null) {
            throw new IllegalArgumentException("tagIds 不能为空。");
        }
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID value : values) {
            if (value == null) {
                throw new IllegalArgumentException("tagIds 不能包含 null。");
            }
            unique.add(value);
        }
        return List.copyOf(unique);
    }

    private static String normalizeKeyword(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.strip();
        return normalized.isEmpty() ? null : normalized;
    }
}
