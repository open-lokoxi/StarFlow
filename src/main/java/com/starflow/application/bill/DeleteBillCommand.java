package com.starflow.application.bill;

import java.util.Objects;
import java.util.UUID;

/** 删除账单命令；确认由账单详细页负责。 */
public record DeleteBillCommand(UUID billId, long baseRevision) {
    public DeleteBillCommand {
        Objects.requireNonNull(billId, "billId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
    }
}
