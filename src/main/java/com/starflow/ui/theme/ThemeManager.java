package com.starflow.ui.theme;

import java.awt.Insets;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

public final class ThemeManager {
    private static final String DEFAULTS_RESOURCE = "com/starflow/ui/theme/starflow.properties";
    private static boolean initialized;

    private ThemeManager() {
    }

    public static synchronized void applySystemTheme() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Swing 主题必须在 EDT 上初始化。");
        }
        if (initialized) {
            return;
        }
        try {
            FlatLaf.registerCustomDefaultsSource(DEFAULTS_RESOURCE);
            FlatLightLaf.setup();
            UIManager.put("Component.focusWidth", 2);
            UIManager.put("Component.focusColor", UiTokens.BRAND);
            UIManager.put("Component.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("Button.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("TextComponent.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("Component.innerFocusWidth", 1);
            UIManager.put("Button.margin", new Insets(6, 14, 6, 14));
            UIManager.put("Panel.background", UiTokens.CONTENT_BG);
            UIManager.put("Component.focusColor", UiTokens.BRAND);
            UIManager.put("TitlePane.background", UiTokens.ELEVATED_BG);
            UIManager.put("TitlePane.inactiveBackground", UiTokens.APP_BG);
            UIManager.put("TitlePane.menuBarEmbedded", false);
            initialized = true;
        } catch (RuntimeException exception) {
            System.err.println("无法加载 FlatLaf，保留 Swing 默认外观：" + exception.getMessage());
        }
    }

    static void resetForTest() {
        initialized = false;
    }
}
