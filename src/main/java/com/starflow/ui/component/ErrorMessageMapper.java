package com.starflow.ui.component;

import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;

/** 服务层错误码到用户提示的唯一 UI 映射。 */
public final class ErrorMessageMapper {
    private ErrorMessageMapper() {
    }

    public static String map(ErrorCode code) {
        return switch (code) {
            case VALIDATION_ERROR -> "请检查输入后重试。";
            case NOT_FOUND -> "目标记录已不存在，请刷新列表。";
            case REFERENCE_CONFLICT -> "所选分类或标签存在引用冲突。";
            case STALE_SNAPSHOT -> "账本已更新，请刷新并重新确认。";
            case SUBMISSION_CONFLICT -> "该账单已提交且内容不同，请勿重复保存。";
            case UNSUPPORTED_FORMAT -> "暂不支持该文件格式。";
            case UNSUPPORTED_FILE_TYPE -> "暂不支持 Excel，请导出为 CSV 后重试。";
            case IMPORT_PREVIEW_STALE -> "账单已变化，请重新预览导入内容。";
            case STORAGE_READ_FAILED -> "读取账本失败，请检查数据目录。";
            case STORAGE_WRITE_FAILED -> "保存失败，请保留当前输入后重试。";
            case UNSUPPORTED_VERSION, UNSUPPORTED_SCHEMA_VERSION ->
                    "账本版本高于当前程序，请升级应用或切换数据目录。";
            case INSTANCE_LOCKED -> "该数据目录正被另一个星记实例使用。";
            case BUSY -> "另一项修改正在保存，请稍后重试。";
            case INTERNAL_ERROR -> "发生内部错误，请保留现场后重试。";
        };
    }

    public static String map(Result.Failure<?> failure) {
        return failure.fieldErrors().isEmpty() ? map(failure.code()) : failure.fieldErrors().getFirst().message();
    }
}
