package com.starflow.ui.theme;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Set;

/** 星记 v1.2 视觉 token 的单一 Java 来源。 */
public final class UiTokens {
    public static final Color APP_BG = new Color(0xF5F5F7);
    public static final Color CONTENT_BG = new Color(0xFCFCFD);
    public static final Color ELEVATED_BG = Color.WHITE;
    public static final Color SIDEBAR_BG = new Color(0xF9F9FB);
    public static final Color SURFACE_MUTED = new Color(0xECECEE);
    public static final Color TABLE_HEADER_BG = new Color(0xF6F7FA);
    public static final Color TEXT_PRIMARY = new Color(0x1D1D1F);
    public static final Color TEXT_SECONDARY = new Color(0x6E6E73);
    public static final Color TEXT_TERTIARY = new Color(0x86868B);
    public static final Color TEXT_PLACEHOLDER = new Color(0xA1A1A6);
    public static final Color BORDER = new Color(0xE5E5EA);
    public static final Color BORDER_STRONG = new Color(0xD1D1D6);
    public static final Color BRAND = new Color(0x0071E3);
    public static final Color BRAND_BRIGHT = new Color(0x007AFF);
    public static final Color BRAND_PRESSED = new Color(0x0066CC);
    public static final Color BRAND_SOFT = new Color(0xEAF3FF);
    public static final Color BRAND_SUBTLE = new Color(0xF2F7FF);
    public static final Color BRAND_BORDER = new Color(0xB8D8FF);
    public static final Color INCOME = new Color(0x248A5B);
    public static final Color INCOME_SOFT = new Color(0xEAF7F0);
    public static final Color INCOME_BORDER = new Color(0xBCE5CE);
    public static final Color EXPENSE = new Color(0xD15B52);
    public static final Color EXPENSE_SOFT = new Color(0xFFF0EE);
    public static final Color EXPENSE_BORDER = new Color(0xF5C2BC);
    public static final Color WARNING = new Color(0xC27A18);
    public static final Color WARNING_SOFT = new Color(0xFFF8EB);
    public static final Color WARNING_BORDER = new Color(0xF2D29B);
    public static final Color ERROR = new Color(0xD92D20);
    public static final Color SUCCESS = new Color(0x2E9B68);
    public static final Color FOCUS = new Color(0x0071E3);
    public static final Color METEOR_START = new Color(0x0071E3);
    public static final Color METEOR_MID = new Color(0x3B9CFF);
    public static final Color METEOR_END = new Color(0x9DD4FF);
    public static final int RADIUS_CARD = 16;
    public static final int RADIUS_CONTROL = 10;
    public static final int RADIUS_BUTTON = 11;
    public static final int PAGE_PADDING = 24;
    public static final int CONTROL_HEIGHT = 36;
    public static final int TITLE_BAR_HEIGHT = 52;

    private UiTokens() {
    }

    public static Font uiFont(int size, int style) {
        Set<String> families = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames());
        String family = families.contains("Microsoft YaHei UI") ? "Microsoft YaHei UI"
                : families.contains("Microsoft YaHei") ? "Microsoft YaHei" : "Segoe UI";
        return new Font(family, style, size);
    }

    public static Font numberFont(int size, int style) {
        Set<String> families = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames());
        String family = families.contains("Segoe UI Variable Display") ? "Segoe UI Variable Display"
                : "Segoe UI";
        return new Font(family, style, size);
    }
}
