package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.ImportFileType;
import com.starflow.domain.enums.ImportStatus;
import com.starflow.domain.validation.DomainChecks;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record ImportBatch(
        UUID id,
        BillSource platform,
        String fileName,
        ImportFileType fileType,
        LocalDateTime importedAt,
        int totalRows,
        int acceptedRows,
        int duplicateRows,
        int invalidRows,
        int skippedRows,
        ImportStatus status) {

    public ImportBatch {
        requireNonNull(id, "id");
        requireNonNull(platform, "platform");
        if (platform == BillSource.MANUAL) {
            throw new DomainValidationException("platform", "导入批次平台不能为 MANUAL。");
        }
        fileName = DomainChecks.requirePathFreeFileName(fileName, "fileName");
        requireNonNull(fileType, "fileType");
        requireNonNull(importedAt, "importedAt");
        DomainChecks.requirePositive(totalRows, "totalRows");
        DomainChecks.requirePositive(acceptedRows, "acceptedRows");
        if (acceptedRows > totalRows) {
            throw new DomainValidationException("acceptedRows", "acceptedRows 不能超过 totalRows。");
        }
        DomainChecks.requireNonNegative(duplicateRows, "duplicateRows");
        DomainChecks.requireNonNegative(invalidRows, "invalidRows");
        DomainChecks.requireNonNegative(skippedRows, "skippedRows");
        requireNonNull(status, "status");
        if (totalRows != acceptedRows + invalidRows + skippedRows) {
            throw new DomainValidationException("totalRows",
                    "totalRows 必须等于 acceptedRows + invalidRows + skippedRows。");
        }
        if (duplicateRows > acceptedRows + skippedRows) {
            throw new DomainValidationException("duplicateRows",
                    "duplicateRows 不能超过 acceptedRows + skippedRows。");
        }
        ImportStatus expected = invalidRows == 0 && skippedRows == 0
                ? ImportStatus.SUCCESS : ImportStatus.PARTIAL;
        if (status != expected) {
            throw new DomainValidationException("status", "status 与导入计数不一致。");
        }
    }
}
