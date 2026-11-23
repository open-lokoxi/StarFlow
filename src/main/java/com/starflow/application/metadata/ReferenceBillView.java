package com.starflow.application.metadata;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.enums.BillType;

/** 删除确认、失效引用提醒和清理页共用的最小账单展示 DTO。 */
public record ReferenceBillView(
        UUID billId,
        LocalDateTime occurredAt,
        BillType type,
        long amountCent,
        String merchantOrPurpose,
        UUID categoryId,
        String categoryName,
        List<UUID> tagIds,
        List<String> tagNames) {

    public ReferenceBillView {
        Objects.requireNonNull(billId, "billId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(merchantOrPurpose, "merchantOrPurpose");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(categoryName, "categoryName");
        tagIds = immutableList(tagIds, "tagIds");
        tagNames = immutableList(tagNames, "tagNames");
        if (tagIds.size() != tagNames.size()) {
            throw new IllegalArgumentException("tagIds 与 tagNames 数量必须一致。");
        }
    }

    private static <T> List<T> immutableList(List<T> values, String field) {
        if (values == null) {
            throw new IllegalArgumentException(field + " 不能为空。");
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(field + " 不能包含 null。");
        }
        return List.copyOf(values);
    }
}
