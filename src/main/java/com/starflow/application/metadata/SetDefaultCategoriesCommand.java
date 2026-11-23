package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/** 一次原子保存收入与支出默认分类。 */
public record SetDefaultCategoriesCommand(
        long baseRevision,
        UUID defaultIncomeCategoryId,
        UUID defaultExpenseCategoryId) {

    public SetDefaultCategoriesCommand {
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        Objects.requireNonNull(defaultIncomeCategoryId, "defaultIncomeCategoryId");
        Objects.requireNonNull(defaultExpenseCategoryId, "defaultExpenseCategoryId");
    }
}
