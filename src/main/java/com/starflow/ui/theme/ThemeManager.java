package com.starflow.ui.theme;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

public final class ThemeManager {
    private ThemeManager() {
    }

    public static void applySystemTheme() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Swing 主题必须在 EDT 上初始化。");
        }

        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException exception) {
            System.err.println("无法加载系统外观，保留 Swing 默认外观：" + exception.getMessage());
        }
    }
}
