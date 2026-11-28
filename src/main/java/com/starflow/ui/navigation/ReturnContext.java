package com.starflow.ui.navigation;

import java.util.Objects;

/**
 * 进入二级页面前保存的返回上下文。
 *
 * <p>state 由返回页面定义。账单页后续用它承载当前周期、公共筛选和列表位置；
 * 在共享查询 DTO 合并前不在这里复制临时筛选类型。
 */
public record ReturnContext<T>(PageId pageId, T state) {
    public ReturnContext {
        Objects.requireNonNull(pageId, "pageId");
    }

    /**
     * 只需恢复页面、没有额外页面状态时使用。
     */
    public static ReturnContext<Void> page(PageId pageId) {
        return new ReturnContext<>(pageId, null);
    }
}
