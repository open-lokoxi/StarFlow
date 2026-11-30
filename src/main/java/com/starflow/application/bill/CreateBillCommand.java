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
 * 新增手动账单的完整业务输入。账单 ID、来源和时间戳由业务服务生成。
 */
public record CreateBillCommand(
        UUID submissionId,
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

    public CreateBillCommand {
        Objects.requireNonNull(submissionId, "submissionId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredDate, "occurredDate");
        Objects.requireNonNull(timePrecision, "timePrecision");
        merchantOrPurpose = requireText(merchantOrPurpose, "merchantOrPurpose");
        Objects.requireNonNull(categoryId, "categoryId");
        tagIds = immutableTagIds(tagIds);
        note = note == null ? "" : note;
        validateTimePrecision(occurredTime, timePrecision);
    }

    private static void validateTimePrecision(LocalTime time, TimePrecision precision) {
        if (precision == TimePrecision.SECOND && time == null) {
            throw new IllegalArgumentException("SECOND 精度必须提供 occurredTime。");
        }
        if (precision == TimePrecision.DATE && time != null) {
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

    static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空。");
        }
        return value;
    }
}
