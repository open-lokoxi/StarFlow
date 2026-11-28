package com.starflow.ui;

/**
 * 页面的最小交互状态。EMPTY 表示没有可展示数据，ERROR 仍允许用户修正后重试。
 */
public enum UiState {
    EMPTY,
    READY,
    BUSY,
    ERROR
}
