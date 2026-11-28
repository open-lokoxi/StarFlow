package com.starflow.ui.navigation;

/**
 * 内部页面标识。只有 ENTRY、BILLS、IMPORT 对应主导航；ENTRY_SETTINGS 是二级页面。
 */
public enum PageId {
    ENTRY(true),
    ENTRY_SETTINGS(false),
    BILLS(true),
    IMPORT(true);

    private final boolean primaryNavigation;

    PageId(boolean primaryNavigation) {
        this.primaryNavigation = primaryNavigation;
    }

    public boolean isPrimaryNavigation() {
        return primaryNavigation;
    }
}
