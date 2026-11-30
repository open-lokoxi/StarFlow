package com.starflow.application.result;

import java.util.List;
import java.util.Objects;

import com.starflow.application.commit.NotificationFailure;

/**
 * 一次已写入磁盘并安装快照的业务命令结果。
 *
 * <p>{@code committed=false} 仅用于幂等命中：目标状态已经存在，本次调用没有新增磁盘变更。
 * 通知监听器失败不影响已提交事实，通过 warnings 返回。
 */
// Void-valued successful commands intentionally carry a null value.
public record CommandSuccess<T>(
        T value,
        long revision,
        boolean committed,
        List<NotificationFailure> warnings) {

    public CommandSuccess {
        if (revision < 0) {
            throw new IllegalArgumentException("revision 不能为负数。");
        }
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        if (warnings.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("warnings 不能包含 null。");
        }
    }

    public static <T> CommandSuccess<T> committed(T value, long revision,
                                                   List<NotificationFailure> warnings) {
        return new CommandSuccess<>(value, revision, true, warnings);
    }

    public static <T> CommandSuccess<T> alreadyApplied(T value, long revision) {
        return new CommandSuccess<>(value, revision, false, List.of());
    }
}
