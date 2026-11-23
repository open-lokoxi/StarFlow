package com.starflow.application.bill;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;

/**
 * 编辑已有账单的全部可编辑业务字段。
 */
public record UpdateBillCommand(
        UUID billId,
        long baseRevision,
        long amountCent,
        BillType type,
        LocalDate occurredDate,
        LocalTime occurredTime,
        TimePrecision timePrecision,
        String merchantOrPurpose,
        UUID categoryId,
        List<UUID> tagIds,
        PaymentMethod paymentMethod,
        String note) {

    public UpdateBillCommand {
        Objects.requireNonNull(billId, "billId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredDate, "occurredDate");
        Objects.requireNonNull(timePrecision, "timePrecision");
        merchantOrPurpose = CreateBillCommand.requireText(merchantOrPurpose, "merchantOrPurpose");
        Objects.requireNonNull(categoryId, "categoryId");
        tagIds = immutableTagIds(tagIds);
        note = note == null ? "" : note;
        if (timePrecision == TimePrecision.SECOND && occurredTime == null) {
            throw new IllegalArgumentException("SECOND 精度必须提供 occurredTime。");
        }
        if (timePrecision == TimePrecision.DATE && occurredTime != null) {
            throw new IllegalArgumentException("DATE 精度不能提供 occurredTime。");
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
