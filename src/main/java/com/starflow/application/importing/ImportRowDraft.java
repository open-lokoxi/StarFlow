package com.starflow.application.importing;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;

public record ImportRowDraft(
        String rowId,
        int rowNumber,
        List<String> rawCells,
        String dateText,
        String timeText,
        BillType type,
        String amountText,
        long parsedAmountCent,
        String purpose,
        String note,
        PaymentMethod paymentMethod,
        String fileCategoryName,
        UUID fileCategoryId,
        UUID aiCategoryId,
        UUID selectedCategoryId,
        boolean userConfirmedCategory,
        ImportDecisionState decisionState,
        String decisionNote,
        boolean duplicate,
        String duplicateSource,
        boolean invalid,
        String invalidReason,
        boolean explicitlySkippedInvalid,
        boolean selected) {
    public ImportRowDraft {
        if (rowId == null || rowId.isBlank()) {
            throw new IllegalArgumentException("rowId 不能为空。");
        }
        if (rowNumber < 1) {
            throw new IllegalArgumentException("rowNumber 必须为正数。");
        }
        rawCells = List.copyOf(Objects.requireNonNull(rawCells, "rawCells"));
        dateText = text(dateText);
        timeText = text(timeText);
        amountText = text(amountText);
        purpose = text(purpose);
        note = text(note);
        fileCategoryName = text(fileCategoryName);
        decisionState = Objects.requireNonNull(decisionState, "decisionState");
        decisionNote = text(decisionNote);
        duplicateSource = text(duplicateSource);
        invalidReason = text(invalidReason);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
