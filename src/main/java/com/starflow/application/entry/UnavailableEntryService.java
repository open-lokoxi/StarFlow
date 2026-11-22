package com.starflow.application.entry;

import java.util.Objects;

import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;

/**
 * DEV-06 的占位适配器：接口已可替换，但新增账单的业务提交属于后续任务，不得伪造成功。
 */
public final class UnavailableEntryService implements EntryService {
    private static final String MESSAGE = "保存服务尚未接入；当前草稿仍保留，未写入账本。";

    @Override
    public Result<EntrySubmission> submit(EntryDraft draft) {
        Objects.requireNonNull(draft, "draft");
        return Result.Failure.of(ErrorCode.INTERNAL_ERROR, MESSAGE);
    }
}
