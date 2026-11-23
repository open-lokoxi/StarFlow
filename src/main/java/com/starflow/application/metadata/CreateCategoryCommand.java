package com.starflow.application.metadata;

import java.util.Objects;

import com.starflow.domain.enums.CategoryScope;

/** 新增分类输入；ID、时间戳和 builtIn 由业务服务生成。 */
public record CreateCategoryCommand(
        String name,
        CategoryScope scope,
        String iconKey,
        String colorHex,
        boolean enabled) {

    public CreateCategoryCommand {
        name = requireText(name, "name");
        Objects.requireNonNull(scope, "scope");
        iconKey = blankToNull(iconKey);
        Objects.requireNonNull(colorHex, "colorHex");
    }

    static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空。");
        }
        return value.strip();
    }

    static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.strip();
        return normalized.isEmpty() ? null : normalized;
    }
}
