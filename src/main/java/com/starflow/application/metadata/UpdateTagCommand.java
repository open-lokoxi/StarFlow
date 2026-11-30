package com.starflow.application.metadata;

import java.util.Objects;
import java.util.UUID;

/** 编辑标签命令，携带页面所见快照版本。 */
public record UpdateTagCommand(UUID tagId, long baseRevision, String name, String colorHex) {
    public UpdateTagCommand {
        Objects.requireNonNull(tagId, "tagId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name 不能为空。");
        }
        name = name.strip();
        Objects.requireNonNull(colorHex, "colorHex");
    }
}
