package com.starflow.application.importing;

import java.time.LocalDate;

import com.starflow.domain.model.ImportBatch;

public record ImportResult(
        ImportBatch batch,
        int retainedDuplicateCount,
        int duplicateSkippedCount,
        LocalDate latestOccurredDate) {
}
