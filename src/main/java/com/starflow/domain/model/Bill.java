package com.starflow.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Clock;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.validation.DomainChecks;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record Bill(
        UUID id,
        UUID submissionId,
        long amountCent,
        BillType type,
        LocalDateTime occurredAt,
        TimePrecision timePrecision,
        String merchantOrPurpose,
        UUID categoryId,
        List<UUID> tagIds,
        PaymentMethod paymentMethod,
        String note,
        BillSource source,
        UUID importBatchId,
        String dedupKey,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static final int MAX_TAGS = 10;

    public Bill {
        requireNonNull(id, "id");
        requireNonNull(submissionId, "submissionId");
        DomainChecks.requireAmountCent(amountCent);
        requireNonNull(type, "type");
        requireNonNull(occurredAt, "occurredAt");
        requireNonNull(timePrecision, "timePrecision");
        if (timePrecision == TimePrecision.DATE && !occurredAt.toLocalTime().equals(LocalTime.MIDNIGHT)) {
            throw new DomainValidationException("occurredAt", "DATE 精度的发生时间必须为 00:00:00。");
        }
        if (occurredAt.getNano() != 0) {
            throw new DomainValidationException("occurredAt", "发生时间精度不能小于秒。");
        }
        merchantOrPurpose = DomainChecks.requireText(merchantOrPurpose, "merchantOrPurpose", 100);
        requireNonNull(categoryId, "categoryId");
        tagIds = immutableTagIds(tagIds);
        note = DomainChecks.optionalText(note, "note", 500);
        requireNonNull(source, "source");
        dedupKey = DomainChecks.optionalDeduplicationKey(dedupKey, "dedupKey");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (createdAt.getNano() != 0 || updatedAt.getNano() != 0) {
            throw new DomainValidationException("updatedAt", "创建和更新时间精度不能小于秒。");
        }
        if (updatedAt.isBefore(createdAt)) {
            throw new DomainValidationException("updatedAt", "updatedAt 不能早于 createdAt。");
        }
        validateSourceAndBatch(source, importBatchId);
    }

    public Bill withUpdatedAt(LocalDateTime nextUpdatedAt) {
        return new Bill(id, submissionId, amountCent, type, occurredAt, timePrecision, merchantOrPurpose,
                categoryId, tagIds, paymentMethod, note, source, importBatchId, dedupKey,
                createdAt, nextUpdatedAt);
    }

    public static void requireNotFuture(LocalDate date, Clock clock) {
        requireNonNull(date, "date");
        requireNonNull(clock, "clock");
        if (date.isAfter(LocalDate.now(clock))) {
            throw new DomainValidationException("occurredAt", "首版不允许记录未来日期。");
        }
    }

    private static List<UUID> immutableTagIds(List<UUID> values) {
        if (values == null) {
            throw new DomainValidationException("tagIds", "tagIds 不能为空。");
        }
        if (values.size() > MAX_TAGS) {
            throw new DomainValidationException("tagIds", "tagIds 最多包含 10 个标签。");
        }
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID value : values) {
            if (value == null) {
                throw new DomainValidationException("tagIds", "tagIds 不能包含 null。");
            }
            if (!unique.add(value)) {
                throw new DomainValidationException("tagIds", "tagIds 不能包含重复 ID。");
            }
        }
        return List.copyOf(unique);
    }

    private static void validateSourceAndBatch(BillSource source, UUID importBatchId) {
        if (source == BillSource.MANUAL && importBatchId != null) {
            throw new DomainValidationException("importBatchId", "手动账单不能关联导入批次。");
        }
        if (source != BillSource.MANUAL && importBatchId == null) {
            throw new DomainValidationException("importBatchId", "非手动账单必须关联导入批次。");
        }
    }

    @Override
    public List<UUID> tagIds() {
        return Collections.unmodifiableList(tagIds);
    }
}
