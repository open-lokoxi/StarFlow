package com.starflow.application.bill;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 修改账单分类与标签引用。用于停用分类/标签后的批量清理。
 */
public record UpdateBillReferencesCommand(
        long baseRevision,
        List<Entry> entries) {

    public static final int MAX_ENTRIES = 500;

    public UpdateBillReferencesCommand {
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("entries 不能为空。");
        }
        if (entries.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("单次最多修改 " + MAX_ENTRIES + " 笔账单。");
        }
        Set<UUID> seen = new LinkedHashSet<>();
        for (Entry entry : entries) {
            Objects.requireNonNull(entry, "entries 不能包含 null。");
            if (!seen.add(entry.billId())) {
                throw new IllegalArgumentException("entries 不能包含重复 billId。");
            }
        }
        entries = List.copyOf(entries);
    }

    /** 一条账单的最终分类和完整标签集合。 */
    public record Entry(UUID billId, UUID categoryId, List<UUID> tagIds) {
        public Entry {
            Objects.requireNonNull(billId, "billId");
            Objects.requireNonNull(categoryId, "categoryId");
            tagIds = immutableTagIds(tagIds);
        }
    }

    private static List<UUID> immutableTagIds(List<UUID> values) {
        if (values == null) {
            throw new IllegalArgumentException("tagIds 不能为空。");
        }
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID value : values) {
            if (value == null) {
                throw new IllegalArgumentException("tagIds 不能包含 null。");
            }
            if (!unique.add(value)) {
                throw new IllegalArgumentException("tagIds 不能包含重复 ID。");
            }
        }
        return List.copyOf(unique);
    }
}
