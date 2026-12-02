package com.starflow.ui.theme;

import java.awt.Color;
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
            UIManager.put("Component.innerFocusWidth", 0);
            UIManager.put("Component.focusColor", new Color(0x4D0071E3, true));
            UIManager.put("Component.focusedBorderColor", UiTokens.BRAND);
            UIManager.put("Component.borderColor", UiTokens.BORDER_STRONG);
            UIManager.put("Component.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("Button.arc", UiTokens.RADIUS_BUTTON);
            UIManager.put("TextComponent.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("ComboBox.arc", UiTokens.RADIUS_CONTROL);
            UIManager.put("Button.margin", new Insets(6, 14, 6, 14));
            UIManager.put("Button.background", UiTokens.ELEVATED_BG);
            UIManager.put("Button.foreground", UiTokens.TEXT_PRIMARY);
            UIManager.put("Button.borderColor", UiTokens.BORDER_STRONG);
            UIManager.put("Button.hoverBackground", new Color(0xF4F5F7));
            UIManager.put("Button.pressedBackground", new Color(0xEBECEF));
            UIManager.put("TextField.background", UiTokens.ELEVATED_BG);
            UIManager.put("TextArea.background", UiTokens.ELEVATED_BG);
            UIManager.put("ComboBox.background", UiTokens.ELEVATED_BG);
            UIManager.put("Panel.background", UiTokens.CONTENT_BG);
            UIManager.put("ScrollBar.width", 10);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
            UIManager.put("ScrollBar.track", UiTokens.APP_BG);
            UIManager.put("ScrollBar.thumb", new Color(0xC7C7CC));
            UIManager.put("ScrollBar.hoverThumbColor", new Color(0xA1A1A6));
            UIManager.put("Table.rowHeight", 38);
            UIManager.put("Table.showHorizontalLines", true);
            UIManager.put("Table.showVerticalLines", false);
            UIManager.put("Table.gridColor", UiTokens.BORDER);
            UIManager.put("Table.selectionBackground", UiTokens.BRAND_SOFT);
            UIManager.put("Table.selectionForeground", UiTokens.TEXT_PRIMARY);
            UIManager.put("TableHeader.background", UiTokens.TABLE_HEADER_BG);
            UIManager.put("TableHeader.foreground", UiTokens.TEXT_SECONDARY);
            UIManager.put("TableHeader.height", 36);
            UIManager.put("TableHeader.separatorColor", UiTokens.BORDER);
            UIManager.put("TableHeader.bottomSeparatorColor", UiTokens.BORDER);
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
