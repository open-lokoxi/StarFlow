package com.starflow.application.query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;

/**
 * 账单列表的一行。分类名、分类色和标签名在查询时解析，页面不必再查快照索引。
 * 本对象是展示数据，修改账单仍需通过业务服务提交。
 */
public record BillView(
        UUID id,
        LocalDateTime occurredAt,
        TimePrecision timePrecision,
        BillType type,
        long amountCent,
        String merchantOrPurpose,
        UUID categoryId,
        String categoryName,
        String categoryColorHex,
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
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(merchantOrPurpose, "merchantOrPurpose");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(categoryName, "categoryName");
        Objects.requireNonNull(categoryColorHex, "categoryColorHex");
        tagIds = immutableList(tagIds, "tagIds");
        tagNames = immutableList(tagNames, "tagNames");
        if (tagIds.size() != tagNames.size()) {
            throw new IllegalArgumentException("tagIds 与 tagNames 的数量必须一致。");
        }
        note = Objects.requireNonNull(note, "note");
        Objects.requireNonNull(source, "source");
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
