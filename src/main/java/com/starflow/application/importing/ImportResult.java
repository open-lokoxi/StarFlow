package com.starflow.application.importing;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.model.ImportBatch;

public record ImportResult(
        ImportBatch batch,
        int retainedDuplicateCount,
        int duplicateSkippedCount,
        LocalDate latestOccurredDate) {
    public ImportResult {
        Objects.requireNonNull(batch, "batch");
        if (retainedDuplicateCount < 0 || duplicateSkippedCount < 0) {
            throw new IllegalArgumentException("重复计数不能为负数。");
        }
        if (duplicateSkippedCount > batch.skippedRows()) {
            throw new IllegalArgumentException("duplicateSkippedCount 不能超过 skippedRows。");
        }
        if (retainedDuplicateCount + duplicateSkippedCount > batch.duplicateRows()) {
            throw new IllegalArgumentException("重复计数不能超过批次的 duplicateRows。");
        }
    }
}
