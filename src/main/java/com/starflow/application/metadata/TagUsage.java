package com.starflow.application.metadata;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 标签删除确认所需的引用摘要。 */
public record TagUsage(UUID tagId, String tagName, List<ReferenceBillView> bills) {
    public TagUsage {
        Objects.requireNonNull(tagId, "tagId");
        Objects.requireNonNull(tagName, "tagName");
        if (bills == null) {
            throw new IllegalArgumentException("bills 不能为空。");
        }
        if (bills.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("bills 不能包含 null。");
        }
        bills = List.copyOf(bills);
    }

    public int referencedBillCount() {
        return bills.size();
    }
}
