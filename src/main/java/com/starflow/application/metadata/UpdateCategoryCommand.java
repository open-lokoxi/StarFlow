package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.CategoryScope;

/** 编辑分类命令，携带页面所见快照版本。 */
public record UpdateCategoryCommand(
        UUID categoryId,
        long baseRevision,
        String name,
        CategoryScope scope,
        String iconKey,
        String colorHex) {

    public UpdateCategoryCommand {
        Objects.requireNonNull(categoryId, "categoryId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        name = CreateCategoryCommand.requireText(name, "name");
        Objects.requireNonNull(scope, "scope");
        iconKey = CreateCategoryCommand.blankToNull(iconKey);
        Objects.requireNonNull(colorHex, "colorHex");
    }
}
