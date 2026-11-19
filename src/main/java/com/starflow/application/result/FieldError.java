package com.starflow.application.result;

import java.util.Objects;

/**
 * 可定位到输入字段的错误。消息面向用户，不包含底层异常堆栈。
 */
public record FieldError(String field, String message) {
    public FieldError {
        field = requireText(field, "field");
        message = requireText(message, "message");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空。");
        }
        return value;
    }
}
