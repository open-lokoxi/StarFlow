package com.starflow.application.query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;

/** 账单列表只读 DTO；编辑必须按 billId 读取最新快照。 */
public record BillView(
        UUID id,
        LocalDateTime occurredAt,
        TimePrecision timePrecision,
        LocalDateTime createdAt,
        BillType type,
        long amountCent,
        String merchantOrPurpose,
        UUID categoryId,
        String categoryName,
        String categoryIconKey,
        String categoryColorHex,
        boolean categoryEnabled,
        List<UUID> tagIds,
        List<String> tagNames,
        PaymentMethod paymentMethod,
        String note,
        BillSource source,
        UUID importBatchId) {
    public BillView {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(timePrecision, "timePrecision");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(merchantOrPurpose, "merchantOrPurpose");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(categoryName, "categoryName");
        Objects.requireNonNull(categoryColorHex, "categoryColorHex");
        tagIds = List.copyOf(Objects.requireNonNull(tagIds, "tagIds"));
        tagNames = List.copyOf(Objects.requireNonNull(tagNames, "tagNames"));
        if (tagIds.size() != tagNames.size()) {
            throw new IllegalArgumentException("tagIds 与 tagNames 的数量必须一致。");
        }
        note = Objects.requireNonNull(note, "note");
        Objects.requireNonNull(source, "source");
    }
}
