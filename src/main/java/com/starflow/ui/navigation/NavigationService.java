package com.starflow.ui.navigation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;

/**
 * 页面导航与二级页返回上下文。只保存页面状态，不创建或复制 AppData。
 */
public final class NavigationService {
    private final Deque<ReturnContext<?>> returnContexts = new ArrayDeque<>();
    private PageId currentPage = PageId.ENTRY;

    public PageId currentPage() {
        return currentPage;
    }

    public Optional<ReturnContext<?>> currentReturnContext() {
        return Optional.ofNullable(returnContexts.peek());
    }

    public boolean canGoBack() {
        return !returnContexts.isEmpty();
    }

    /**
     * 切换主导航页面，并清除未使用的二级页返回上下文。
     */
    public void openPrimary(PageId pageId) {
        Objects.requireNonNull(pageId, "pageId");
        if (!pageId.isPrimaryNavigation()) {
            throw new IllegalArgumentException("主导航不能打开二级页面：" + pageId);
        }
        currentPage = pageId;
        returnContexts.clear();
    }

    /**
     * 打开二级页面。返回上下文的来源必须等于当前页面。
     */
    public void openSecondary(PageId pageId, ReturnContext<?> returnContext) {
        Objects.requireNonNull(pageId, "pageId");
        Objects.requireNonNull(returnContext, "returnContext");
        if (pageId.isPrimaryNavigation()) {
            throw new IllegalArgumentException("二级导航不能打开主导航页面：" + pageId);
        }
        if (returnContext.pageId() != currentPage) {
            throw new IllegalArgumentException("返回上下文来源与当前页面不一致。");
        }
        returnContexts.push(returnContext);
        currentPage = pageId;
    }

    /**
     * 返回上一级页面；没有待恢复上下文时保持当前页面不变。
     */
    public Optional<ReturnContext<?>> goBack() {
        ReturnContext<?> returnContext = returnContexts.poll();
        if (returnContext == null) {
            return Optional.empty();
        }
        currentPage = returnContext.pageId();
        return Optional.of(returnContext);
    }
}
