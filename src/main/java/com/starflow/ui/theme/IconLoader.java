package com.starflow.ui.theme;

import java.awt.Color;
import java.net.URL;
import java.util.Locale;

import javax.swing.ImageIcon;

import com.formdev.flatlaf.extras.FlatSVGIcon;

/** 只通过应用资源 key 加载 SVG，禁止调用方传入文件路径。 */
public final class IconLoader {
    private IconLoader() {
    }

    public static FlatSVGIcon load(String key, int width, int height) {
        if (key == null || key.isBlank() || !key.matches("[a-z0-9-]+")) {
            return null;
        }
        URL resource = IconLoader.class.getResource("/icons/" + key.toLowerCase(Locale.ROOT) + ".svg");
        if (resource == null) {
            return null;
        }
        return new FlatSVGIcon(resource).derive(width, height);
    }

    public static ImageIcon load(String key, int size, Color color) {
        FlatSVGIcon icon = load(key, size, size);
        if (icon != null && color != null) {
            icon.setColorFilter(new FlatSVGIcon.ColorFilter(ignored -> color));
        }
        return icon;
    }
}
