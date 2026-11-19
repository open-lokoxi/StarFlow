package com.starflow.application.persistence;

import com.starflow.domain.model.AppData;

/**
 * 文件仓储的端口。保存成功表示完整候选已写入主文件。
 */
public interface DataRepository {
    LoadResult load();

    SaveResult saveSnapshot(AppData candidate);

    LoadResult recoverBackup();

    record LoadResult(AppData data, Source source) {
        public enum Source {
            MAIN,
            BACKUP,
            MISSING
        }

        public LoadResult {
            if (source == Source.MISSING) {
                if (data != null) {
                    throw new IllegalArgumentException("missing 加载结果不能包含数据。");
                }
            } else if (data == null) {
                throw new IllegalArgumentException("加载结果必须包含数据。");
            }
        }

        public static LoadResult missing() {
            return new LoadResult(null, Source.MISSING);
        }
    }

    record SaveResult(boolean committed, String message) {
        public SaveResult {
            if (message == null || message.isBlank()) {
                throw new IllegalArgumentException("保存结果必须包含说明。");
            }
        }

        public static SaveResult success() {
            return new SaveResult(true, "账本已保存。");
        }

        public static SaveResult failure(String message) {
            return new SaveResult(false, message);
        }
    }
}