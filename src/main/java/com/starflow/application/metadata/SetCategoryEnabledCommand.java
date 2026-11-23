package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/** 启用或停用分类；默认分类的停用由业务服务拒绝。 */
public record SetCategoryEnabledCommand(UUID categoryId, long baseRevision, boolean enabled) {
    public SetCategoryEnabledCommand {
        Objects.requireNonNull(categoryId, "categoryId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
    }
}
