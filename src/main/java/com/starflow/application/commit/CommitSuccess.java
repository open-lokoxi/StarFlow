package com.starflow.application.commit;

import java.util.List;
import java.util.Objects;

import com.starflow.domain.model.AppSnapshot;

/**
 * 已写入磁盘并安装到内存的提交结果。
 */
public record CommitSuccess(
        long previousRevision,
        long newRevision,
        AppSnapshot snapshot,
        List<NotificationFailure> notificationFailures) {

    public CommitSuccess {
        if (previousRevision < 0) {
            throw new IllegalArgumentException("previousRevision 不能为负数。");
        }
        if (newRevision != previousRevision + 1) {
            throw new IllegalArgumentException("newRevision 必须恰好比 previousRevision 大 1。");
        }
        Objects.requireNonNull(snapshot, "snapshot");
        if (snapshot.revision() != newRevision) {
            throw new IllegalArgumentException("快照 revision 必须等于 newRevision。");
        }
        notificationFailures = notificationFailures == null
                ? List.of() : List.copyOf(notificationFailures);
        if (notificationFailures.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("notificationFailures 不能包含 null。");
        }
    }
}
