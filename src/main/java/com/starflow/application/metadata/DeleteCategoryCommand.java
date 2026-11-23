package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/**
 * 删除分类。始终要求 confirmed=true；有引用时使用替代分类，未指定则使用对应默认分类。
 */
public record DeleteCategoryCommand(
        UUID categoryId,
        long baseRevision,
        boolean confirmed,
        UUID incomeReplacementCategoryId,
        UUID expenseReplacementCategoryId) {

    public DeleteCategoryCommand {
        Objects.requireNonNull(categoryId, "categoryId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        if (!confirmed) {
            throw new IllegalArgumentException("confirmed 必须为 true。");
        }
    }
}