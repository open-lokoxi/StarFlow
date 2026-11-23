package com.starflow.application.metadata;

import java.util.Objects;

/** 新增标签输入；ID、时间戳由业务服务生成。 */
public record CreateTagCommand(String name, String colorHex, boolean enabled) {
    public CreateTagCommand {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name 不能为空。");
        }
        name = name.strip();
        Objects.requireNonNull(colorHex, "colorHex");
    }
}
