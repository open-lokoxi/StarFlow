package com.starflow.infrastructure.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

record TagJson(
        @JsonProperty(value = "id", required = true) UUID id,
        @JsonProperty(value = "name", required = true) String name,
        @JsonProperty(value = "colorHex", required = true) String colorHex,
        @JsonProperty(value = "enabled", required = true) Boolean enabled,
        @JsonProperty(value = "sortOrder", required = true) Integer sortOrder,
        @JsonProperty(value = "createdAt", required = true) LocalDateTime createdAt,
        @JsonProperty(value = "updatedAt", required = true) LocalDateTime updatedAt) {
}