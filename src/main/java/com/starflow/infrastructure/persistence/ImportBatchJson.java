package com.starflow.infrastructure.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.ImportFileType;
import com.starflow.domain.enums.ImportStatus;

record ImportBatchJson(
        @JsonProperty(value = "id", required = true) UUID id,
        @JsonProperty(value = "platform", required = true) BillSource platform,
        @JsonProperty(value = "fileName", required = true) String fileName,
        @JsonProperty(value = "fileType", required = true) ImportFileType fileType,
        @JsonProperty(value = "importedAt", required = true) LocalDateTime importedAt,
        @JsonProperty(value = "totalRows", required = true) Integer totalRows,
        @JsonProperty(value = "acceptedRows", required = true) Integer acceptedRows,
        @JsonProperty(value = "duplicateRows", required = true) Integer duplicateRows,
        @JsonProperty(value = "invalidRows", required = true) Integer invalidRows,
        @JsonProperty(value = "skippedRows", required = true) Integer skippedRows,
        @JsonProperty(value = "status", required = true) ImportStatus status) {
}