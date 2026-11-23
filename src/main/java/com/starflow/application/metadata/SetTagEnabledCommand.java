package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/** 启用或停用标签。 */
public record SetTagEnabledCommand(UUID tagId, long baseRevision, boolean enabled) {
    public SetTagEnabledCommand {
        Objects.requireNonNull(tagId, "tagId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
    }
}
