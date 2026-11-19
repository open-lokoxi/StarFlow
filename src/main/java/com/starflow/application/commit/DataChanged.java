package com.starflow.application.commit;

import java.util.Objects;

import com.starflow.domain.model.AppSnapshot;

/**
 * 一次成功提交后的变更事件。事件在快照安装完成后同步发布。
 */
public record DataChanged(long previousRevision, long newRevision, AppSnapshot snapshot) {
    public DataChanged {
        if (previousRevision < 0) {
            throw new IllegalArgumentException("previousRevision 不能为负数。");
        }
        if (newRevision <= previousRevision) {
            throw new IllegalArgumentException("newRevision 必须大于 previousRevision。");
        }
        Objects.requireNonNull(snapshot, "snapshot");
        if (snapshot.revision() != newRevision) {
            throw new IllegalArgumentException("事件快照 revision 必须等于 newRevision。");
        }
    }
}
