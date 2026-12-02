package com.starflow.application.importing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.Category;

public final class UnavailableAiCategoryAdvisor implements AiCategoryAdvisor {
    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public String unavailableReason() {
        return "AI 分析暂不可用，将使用普通导入流程。";
    }

    @Override
    public Optional<UUID> suggestCategory(String purpose, BillType type, List<Category> enabledCategories) {
        return Optional.empty();
    }
}
