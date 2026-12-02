package com.starflow.application.query;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.BillSource;

public record ImportBatchSummaryView(
        UUID batchId,
        String fileName,
        BillSource platform,
        LocalDateTime importedAt,
        int acceptedRows,
        LocalDate latestOccurredDate) {
    public ImportBatchSummaryView {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(importedAt, "importedAt");
    }
}
