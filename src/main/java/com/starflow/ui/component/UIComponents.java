package com.starflow.ui.component;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;

import com.starflow.ui.theme.UiTokens;

/** G3 共用的小型 Swing 构建器，避免页面各自复制视觉规则。 */
public final class UIComponents {
    private UIComponents() {
    }

    public static JPanel card() {
        JPanel panel = new JPanel();
        panel.setOpaque(true);
        panel.setBackground(UiTokens.ELEVATED_BG);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                new EmptyBorder(16, 16, 16, 16)));
        return panel;
    }

    public static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(24, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel secondary(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(UiTokens.TEXT_SECONDARY);
        return label;
    }

    public static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(UiTokens.BRAND);
        button.setForeground(Color.WHITE);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setMargin(new Insets(8, 16, 8, 16));
        return button;
    }

    public static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(UiTokens.ELEVATED_BG);
        button.setForeground(UiTokens.TEXT_PRIMARY);
        return button;
    }

    public static JTextField textField(String placeholder) {
        JTextField field = new JTextField();
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.setPreferredSize(new Dimension(200, UiTokens.CONTROL_HEIGHT));
        return field;
    }

    public static JTextArea textArea(String placeholder) {
        JTextArea area = new JTextArea();
        area.putClientProperty("JTextArea.placeholderText", placeholder);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }
}
