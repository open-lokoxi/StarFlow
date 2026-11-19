package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.validation.DomainChecks;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record Category(
        UUID id,
        String name,
        CategoryScope scope,
        String iconKey,
        String colorHex,
        boolean enabled,
        boolean builtIn,
        int sortOrder,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public Category {
        requireNonNull(id, "id");
        name = DomainChecks.requireText(name, "name", 30);
        requireNonNull(scope, "scope");
        if (iconKey != null) {
            iconKey = DomainChecks.optionalText(iconKey, "iconKey", 40);
            if (iconKey.isEmpty()) {
                iconKey = null;
            }
        }
        colorHex = DomainChecks.requireColorHex(colorHex, "colorHex");
        DomainChecks.requireNonNegative(sortOrder, "sortOrder");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (updatedAt.isBefore(createdAt)) {
            throw new DomainValidationException("updatedAt", "updatedAt 不能早于 createdAt。");
        }
    }
}
