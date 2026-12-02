package com.starflow.application.importing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.Category;

public interface AiCategoryAdvisor {
    boolean isAvailable();

    String unavailableReason();

    Optional<UUID> suggestCategory(String purpose, BillType type, List<Category> enabledCategories);
}
