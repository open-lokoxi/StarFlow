package com.starflow.infrastructure.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;

record BillJson(
        @JsonProperty(value = "id", required = true) UUID id,
        @JsonProperty(value = "submissionId", required = true) UUID submissionId,
        @JsonProperty(value = "amountCent", required = true) Long amountCent,
        @JsonProperty(value = "type", required = true) BillType type,
        @JsonProperty(value = "occurredAt", required = true) LocalDateTime occurredAt,
        @JsonProperty(value = "timePrecision", required = true) TimePrecision timePrecision,
        @JsonProperty(value = "merchantOrPurpose", required = true) String merchantOrPurpose,
        @JsonProperty(value = "categoryId", required = true) UUID categoryId,
        @JsonProperty(value = "tagIds", required = true) List<UUID> tagIds,
        @JsonProperty(value = "paymentMethod", required = true) PaymentMethod paymentMethod,
        @JsonProperty(value = "note", required = true) String note,
        @JsonProperty(value = "source", required = true) BillSource source,
        @JsonProperty(value = "importBatchId", required = true) UUID importBatchId,
        @JsonProperty(value = "dedupKey", required = true) String dedupKey,
        @JsonProperty(value = "createdAt", required = true) LocalDateTime createdAt,
        @JsonProperty(value = "updatedAt", required = true) LocalDateTime updatedAt) {
}
