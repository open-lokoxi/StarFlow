package com.starflow.application.entry;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.enums.BillType;

/**
 * 未提交的新增账单输入。
 *
 * <p>只有新增流程使用草稿；编辑账单不使用草稿。submissionId 在进入新增流程时生成，
 * 并随明确保存的 draft.json 持久化，用于新增账单的幂等重试。
 */
public record EntryDraft(
        UUID submissionId,
        BillType type,
        String amount,
        String date,
        String time,
        String purpose,
        UUID categoryId,
        List<UUID> tagIds,
        String paymentMethod,
        String note) {

    public EntryDraft {
        Objects.requireNonNull(submissionId, "submissionId");
        Objects.requireNonNull(type, "type");
        amount = normalize(amount);
        date = normalize(date);
        time = normalize(time);
        purpose = normalize(purpose);
        tagIds = immutableTagIds(tagIds);
        paymentMethod = normalize(paymentMethod);
        note = normalize(note);
    }

    /**
     * 兼容 DEV-06 旧草稿的临时构造器；新代码必须显式提供 submissionId、categoryId 和 tagIds。
     */
    @Deprecated
    public EntryDraft(BillType type, String amount, String date, String time,
                      String purpose, String paymentMethod, String note) {
        this(UUID.randomUUID(), type, amount, date, time, purpose, null, List.of(),
                paymentMethod, note);
    }

    private static List<UUID> immutableTagIds(List<UUID> values) {
        if (values == null) {
            return List.of();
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

    private static String normalize(String value) {
        return value == null ? "" : value;
    }
}
