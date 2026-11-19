package com.starflow.application.persistence;

/**
 * 存储读取、写入或恢复失败。异常消息用于诊断，不代替上层用户提示。
 */
public class StorageException extends RuntimeException {
    private final StorageFailure failure;
    private final boolean recoveryAvailable;

    public StorageException(StorageFailure failure, String message) {
        this(failure, false, message, null);
    }

    public StorageException(StorageFailure failure, String message, Throwable cause) {
        this(failure, false, message, cause);
    }

    public StorageException(StorageFailure failure, boolean recoveryAvailable,
                            String message, Throwable cause) {
        super(message, cause);
        if (failure == null) {
            throw new IllegalArgumentException("failure 不能为空。");
        }
        this.failure = failure;
        this.recoveryAvailable = recoveryAvailable;
    }

    public StorageFailure failure() {
        return failure;
    }

    public boolean recoveryAvailable() {
        return recoveryAvailable;
    }

    public enum StorageFailure {
        READ_FAILED,
        WRITE_FAILED,
        INVALID_DATA,
        UNSUPPORTED_VERSION,
        RECOVERY_NOT_AVAILABLE
    }
}