package com.starflow.application.result;

/**
 * 应用层错误码。存储异常在提交边界转换，其他层不依赖异常消息判断错误。
 */
public enum ErrorCode {
    VALIDATION_ERROR,
    NOT_FOUND,
    REFERENCE_CONFLICT,
    STALE_SNAPSHOT,
    SUBMISSION_CONFLICT,
    UNSUPPORTED_FORMAT,
    IMPORT_PREVIEW_STALE,
    STORAGE_READ_FAILED,
    STORAGE_WRITE_FAILED,
    UNSUPPORTED_VERSION,
    INSTANCE_LOCKED,
    BUSY,
    INTERNAL_ERROR
}
