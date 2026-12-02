package com.starflow.ui.component;

import java.awt.BorderLayout;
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

/** 三主页共享的轻量 Swing 视觉构件，避免页面各自复制样式。 */
public final class UIComponents {
    private UIComponents() {
    }

    public static JPanel page() {
        JPanel panel = new JPanel(new BorderLayout(0, 18));
        panel.setOpaque(true);
        panel.setBackground(UiTokens.APP_BG);
        panel.setBorder(new EmptyBorder(UiTokens.PAGE_PADDING, UiTokens.PAGE_PADDING,
                UiTokens.PAGE_PADDING, UiTokens.PAGE_PADDING));
        return panel;
    }

    public static JPanel pageHeader(String title, String subtitle) {
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        JLabel heading = title(title);
        header.add(heading, BorderLayout.NORTH);
        if (subtitle != null && !subtitle.isBlank()) {
            header.add(secondary(subtitle), BorderLayout.CENTER);
        }
        return header;
    }

    public static JPanel card() {
        return card(new BorderLayout(0, 12));
    }

    public static JPanel card(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(true);
        panel.setBackground(UiTokens.ELEVATED_BG);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                new EmptyBorder(18, 20, 18, 20)));
        return panel;
    }

    public static JPanel subtlePanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(true);
        panel.setBackground(UiTokens.CONTENT_BG);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                new EmptyBorder(14, 16, 14, 16)));
        return panel;
    }

    public static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(28, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(16, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel secondary(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(13, Font.PLAIN));
        label.setForeground(UiTokens.TEXT_SECONDARY);
        return label;
    }

    public static JButton primaryButton(String text) {
        JButton button = baseButton(text);
        button.setBackground(UiTokens.BRAND);
        button.setForeground(Color.WHITE);
        button.putClientProperty("JButton.buttonType", "roundRect");
        return button;
    }

    public static JButton secondaryButton(String text) {
        JButton button = baseButton(text);
        button.setBackground(UiTokens.ELEVATED_BG);
        button.setForeground(UiTokens.TEXT_PRIMARY);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER_STRONG),
                new EmptyBorder(7, 14, 7, 14)));
        return button;
    }

    public static JButton ghostButton(String text) {
        JButton button = baseButton(text);
        button.setBackground(UiTokens.ELEVATED_BG);
        button.setForeground(UiTokens.TEXT_SECONDARY);
        button.setBorder(new EmptyBorder(7, 10, 7, 10));
        return button;
    }

    private static JButton baseButton(String text) {
        JButton button = new JButton(text);
        button.setFont(UiTokens.uiFont(13, Font.BOLD));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setMargin(new Insets(8, 16, 8, 16));
        button.setFocusPainted(true);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        return button;
    }

    public static JTextField textField(String placeholder) {
        JTextField field = new JTextField();
        field.setFont(UiTokens.uiFont(14, Font.PLAIN));
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.setPreferredSize(new Dimension(200, UiTokens.CONTROL_HEIGHT));
        return field;
    }

    public static JTextArea textArea(String placeholder) {
        JTextArea area = new JTextArea();
        area.setFont(UiTokens.uiFont(14, Font.PLAIN));
        area.putClientProperty("JTextArea.placeholderText", placeholder);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }
}
