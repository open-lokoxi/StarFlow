package com.starflow.application.entry;

import com.starflow.application.result.Result;

/**
 * 记一笔页面依赖的服务端口。页面只依赖该接口，具体业务实现可以替换而不改 UI。
 */
public interface EntryService {
    Result<EntrySubmission> submit(EntryDraft draft);

    record EntrySubmission(String billId) {
    }
}
