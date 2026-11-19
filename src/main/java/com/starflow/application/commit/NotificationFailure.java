package com.starflow.application.commit;

import java.util.Objects;

/**
 * 已成功提交后的通知失败。索引对应构造协调器时监听器列表的位置。
 */
public record NotificationFailure(int listenerIndex, Throwable cause) {
    public NotificationFailure {
        if (listenerIndex < 0) {
            throw new IllegalArgumentException("listenerIndex 不能为负数。");
        }
        Objects.requireNonNull(cause, "cause");
    }
}
