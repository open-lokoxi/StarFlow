package com.starflow.application.importing;

import java.util.UUID;

import com.starflow.domain.enums.BillType;

public record ImportRowEditCommand(
        String rowId,
        String dateText,
        BillType type,
        String amountText,
        String purpose,
        UUID selectedCategoryId,
        boolean selected) {
}
