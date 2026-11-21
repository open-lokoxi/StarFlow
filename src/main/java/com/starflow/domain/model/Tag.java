package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.validation.DomainChecks;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record Tag(
        UUID id,
        String name,
        String colorHex,
        boolean enabled,
        int sortOrder,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public Tag {
        requireNonNull(id, "id");
        name = DomainChecks.requireText(name, "name", 30);
        colorHex = DomainChecks.requireColorHex(colorHex, "colorHex");
        DomainChecks.requireNonNegative(sortOrder, "sortOrder");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (updatedAt.isBefore(createdAt)) {
            throw new DomainValidationException("updatedAt", "updatedAt 不能早于 createdAt。");
        }
    }
}
