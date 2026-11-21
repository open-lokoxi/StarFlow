package com.starflow.ui;

import java.util.Objects;
import java.util.function.IntSupplier;

import com.starflow.ui.entry.EntryView;

/**
 * 记一笔离开/关闭的交互状态；不依赖窗口，便于在 headless 环境验证。
 */
final class EntryNavigationController {
    private final EntryView entryView;
    private final IntSupplier draftAction;

    EntryNavigationController(EntryView entryView, IntSupplier draftAction) {
        this.entryView = Objects.requireNonNull(entryView, "entryView");
        this.draftAction = Objects.requireNonNull(draftAction, "draftAction");
    }

    /**
     * 返回 true 表示可以离开或关闭；false 表示用户选择继续编辑或草稿未能保留。
     */
    boolean confirmLeaveDraft() {
        if (entryView.isSubmitting()) {
            return false;
        }
        if (!entryView.hasDirtyDraft()) {
            return true;
        }
        int choice = draftAction.getAsInt();
        if (choice == 0) {
            return entryView.keepDraft();
        }
        if (choice == 1) {
            entryView.discardDraft();
            return true;
        }
        return false;
    }
}
