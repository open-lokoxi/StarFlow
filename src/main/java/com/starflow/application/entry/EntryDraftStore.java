package com.starflow.application.entry;

/**
 * 记一笔草稿的持久化端口。草稿与账本分开保存，不参与业务快照提交。
 */
public interface EntryDraftStore {

    /**
     * 读取已保存草稿；没有草稿返回 null。
     */
    EntryService.EntryDraft load();

    void save(EntryService.EntryDraft draft);

    void clear();
}
