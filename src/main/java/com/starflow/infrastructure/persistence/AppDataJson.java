package com.starflow.infrastructure.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

record AppDataJson(
        @JsonProperty(value = "schemaVersion", required = true) Integer schemaVersion,
        @JsonProperty(value = "savedAt", required = true) LocalDateTime savedAt,
        @JsonProperty(value = "bills", required = true) List<BillJson> bills,
        @JsonProperty(value = "categories", required = true) List<CategoryJson> categories,
        @JsonProperty(value = "tags", required = true) List<TagJson> tags,
        @JsonProperty(value = "importBatches", required = true) List<ImportBatchJson> importBatches,
        @JsonProperty(value = "settings", required = true) SettingsJson settings) {
}