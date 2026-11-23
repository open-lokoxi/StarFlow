package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/** 删除标签；始终要求 confirmed=true，有引用时原子清除账单关联。 */
public record DeleteTagCommand(UUID tagId, long baseRevision, boolean confirmed) {
    public DeleteTagCommand {
        Objects.requireNonNull(tagId, "tagId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        if (!confirmed) {
            throw new IllegalArgumentException("confirmed 必须为 true。");
        }
    }
}