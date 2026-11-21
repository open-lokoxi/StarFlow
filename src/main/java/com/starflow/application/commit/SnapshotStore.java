package com.starflow.application.commit;

import java.util.Objects;

import com.starflow.domain.model.AppSnapshot;

/**
 * 保存当前已提交快照。读取不经过修改门禁；只有提交协调器成功写盘后才能替换。
 */
public final class SnapshotStore {
    private volatile AppSnapshot current;

    public SnapshotStore(AppSnapshot initialSnapshot) {
        current = Objects.requireNonNull(initialSnapshot, "initialSnapshot");
    }

    public AppSnapshot current() {
        return current;
    }

    void installCommitted(AppSnapshot nextSnapshot) {
        AppSnapshot next = Objects.requireNonNull(nextSnapshot, "nextSnapshot");
        AppSnapshot previous = current;
        if (next.revision() != previous.revision() + 1) {
            throw new IllegalStateException("新快照 revision 必须恰好比当前已提交 revision 大 1。");
        }
        current = next;
    }
}
