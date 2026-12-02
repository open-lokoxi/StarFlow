package com.starflow.ui.component;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;

import com.starflow.ui.theme.UiTokens;

/** 三主页共享的轻量 Swing 视觉构件，对齐星记网页原型的圆角卡片、按钮与字体层级。 */
public final class UIComponents {
    private UIComponents() {
    }

    public static JPanel page() {
        JPanel panel = new JPanel(new BorderLayout(0, 16));
        panel.setOpaque(true);
        panel.setBackground(UiTokens.APP_BG);
        panel.setBorder(new EmptyBorder(UiTokens.PAGE_PADDING, UiTokens.PAGE_PADDING,
                UiTokens.PAGE_PADDING, UiTokens.PAGE_PADDING));
        return panel;
    }

    public static JPanel pageHeader(String title, String subtitle) {
        JPanel header = new JPanel(new BorderLayout(0, 4));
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

    public static JPanel card(LayoutManager layout) {
        RoundedPanel panel = new RoundedPanel(layout, UiTokens.RADIUS_CARD,
                UiTokens.CONTENT_BG, UiTokens.BORDER, false);
        panel.setBorder(new EmptyBorder(18, 20, 18, 20));
        return panel;
    }

    public static JPanel elevatedCard(LayoutManager layout, int padV, int padH) {
        RoundedPanel panel = new RoundedPanel(layout, UiTokens.RADIUS_CARD,
                UiTokens.ELEVATED_BG, UiTokens.BORDER, false);
        panel.setBorder(new EmptyBorder(padV, padH, padV, padH));
        return panel;
    }

    public static JPanel roundedBox(LayoutManager layout, int radius, Color bg, Color border,
                                    boolean dashed, Insets padding) {
        RoundedPanel panel = new RoundedPanel(layout, radius, bg, border, dashed);
        panel.setBorder(new EmptyBorder(padding));
        return panel;
    }

    public static JPanel subtlePanel(LayoutManager layout) {
        RoundedPanel panel = new RoundedPanel(layout, 12, UiTokens.CONTENT_BG, UiTokens.BORDER, false);
        panel.setBorder(new EmptyBorder(12, 14, 12, 14));
        return panel;
    }

    public static ScrollablePanel scrollablePanel(LayoutManager layout) {
        return new ScrollablePanel(layout);
    }

    public static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(24, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(15, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(13, Font.BOLD));
        label.setForeground(UiTokens.TEXT_PRIMARY);
        return label;
    }

    public static JLabel secondary(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(13, Font.PLAIN));
        label.setForeground(UiTokens.TEXT_SECONDARY);
        return label;
    }

    public static JLabel tertiary(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTokens.uiFont(12, Font.PLAIN));
        label.setForeground(UiTokens.TEXT_TERTIARY);
        return label;
    }

    public static JButton primaryButton(String text) {
        JButton button = baseButton(text);
        stylePrimaryButton(button);
        return button;
    }

    public static void stylePrimaryButton(JButton button) {
        configureBaseButton(button);
        button.setFont(UiTokens.uiFont(13, Font.BOLD));
        button.setBackground(UiTokens.BRAND);
        button.setForeground(Color.WHITE);
        button.putClientProperty("FlatLaf.style",
                "arc: 11; background: #0071E3; foreground: #FFFFFF; borderColor: #0071E3;"
                        + " hoverBackground: #007AFF; pressedBackground: #0066CC;"
                        + " disabledBackground: #9DC8F5; disabledText: #FFFFFF");
    }

    public static JButton secondaryButton(String text) {
        JButton button = baseButton(text);
        styleSecondaryButton(button);
        return button;
    }

    public static void styleSecondaryButton(JButton button) {
        configureBaseButton(button);
        button.setFont(UiTokens.uiFont(13, Font.PLAIN));
        button.setBackground(UiTokens.ELEVATED_BG);
        button.setForeground(UiTokens.TEXT_PRIMARY);
        button.putClientProperty("FlatLaf.style",
                "arc: 11; background: #FFFFFF; foreground: #1D1D1F; borderColor: #D1D1D6;"
                        + " hoverBackground: #F4F5F7; hoverBorderColor: #C4C4CA; pressedBackground: #EBECEF");
    }

    public static void styleSoftButton(JButton button) {
        configureBaseButton(button);
        button.setFont(UiTokens.uiFont(13, Font.BOLD));
        button.setBackground(UiTokens.BRAND_SOFT);
        button.setForeground(UiTokens.BRAND);
        button.putClientProperty("FlatLaf.style",
                "arc: 11; background: #EAF3FF; foreground: #0071E3; borderColor: #B8D8FF;"
                        + " hoverBackground: #DCEBFF; pressedBackground: #CDE2FF");
    }

    public static void styleDangerButton(JButton button) {
        configureBaseButton(button);
        button.setFont(UiTokens.uiFont(13, Font.PLAIN));
        button.setBackground(UiTokens.EXPENSE_SOFT);
        button.setForeground(UiTokens.ERROR);
        button.putClientProperty("FlatLaf.style",
                "arc: 11; background: #FFF0EE; foreground: #D92D20; borderColor: #F3C3BE;"
                        + " hoverBackground: #FFE3DF; pressedBackground: #FFD4CE");
    }

    public static JButton ghostButton(String text) {
        JButton button = baseButton(text);
        styleGhostButton(button);
        return button;
    }

    public static void styleGhostButton(JButton button) {
        configureBaseButton(button);
        button.setFont(UiTokens.uiFont(13, Font.PLAIN));
        button.setBackground(new Color(0, 0, 0, 0));
        button.setForeground(UiTokens.TEXT_SECONDARY);
        button.putClientProperty("FlatLaf.style",
                "arc: 9; background: null; borderWidth: 0; foreground: #6E6E73;"
                        + " hoverBackground: #0F3C3C43; hoverForeground: #1D1D1F");
    }

    public static void styleLinkButton(JButton button) {
        button.setFont(UiTokens.uiFont(12, Font.BOLD));
        button.setForeground(UiTokens.BRAND);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setContentAreaFilled(false);
        button.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        button.setFocusPainted(false);
    }

    public static JLabel statusPill(String text, Color bg, Color border, Color fg) {
        JLabel pill = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int arc = getHeight();
                    g.setColor(getBackground());
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                    Color borderColor = (Color) getClientProperty("pill.border");
                    if (borderColor != null) {
                        g.setColor(borderColor);
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(g0);
            }
        };
        pill.setOpaque(false);
        pill.setBackground(bg);
        pill.setForeground(fg);
        pill.putClientProperty("pill.border", border);
        pill.setFont(UiTokens.uiFont(12, Font.BOLD));
        pill.setBorder(new EmptyBorder(4, 11, 4, 11));
        return pill;
    }

    public static void updateStatusPill(JLabel pill, String text, Color bg, Color border, Color fg) {
        pill.setText(text);
        pill.setBackground(bg);
        pill.setForeground(fg);
        pill.putClientProperty("pill.border", border);
        pill.repaint();
    }

    /** 品牌流星尾迹装饰条（34x3 渐变胶囊）。 */
    public static JPanel meteorTrail() {
        JPanel trail = new JPanel() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int y = (getHeight() - 3) / 2;
                    g.setPaint(new GradientPaint(0, y, UiTokens.METEOR_START,
                            getWidth(), y, UiTokens.METEOR_END));
                    g.fillRoundRect(0, y, getWidth(), 3, 3, 3);
                } finally {
                    g.dispose();
                }
            }
        };
        trail.setOpaque(false);
        trail.setPreferredSize(new Dimension(34, 14));
        return trail;
    }

    /** 矢量四芒星图标，替代 Windows 字体缺失的 ✦ 字符。 */
    public static Icon brandStarIcon(int size, Color color) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    double cx = x + size / 2.0;
                    double cy = y + size / 2.0;
                    double r = size * 0.48;
                    double inner = size * 0.14;
                    GeneralPath star = new GeneralPath();
                    star.moveTo(cx, cy - r);
                    star.quadTo(cx + inner * 0.6, cy - inner * 0.6, cx + r, cy);
                    star.quadTo(cx + inner * 0.6, cy + inner * 0.6, cx, cy + r);
                    star.quadTo(cx - inner * 0.6, cy + inner * 0.6, cx - r, cy);
                    star.quadTo(cx - inner * 0.6, cy - inner * 0.6, cx, cy - r);
                    star.closePath();
                    g.setColor(color);
                    g.fill(star);
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    private static JButton baseButton(String text) {
        JButton button = new JButton(text);
        configureBaseButton(button);
        return button;
    }

    private static void configureBaseButton(JButton button) {
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setMargin(new Insets(7, 15, 7, 15));
        button.setFocusPainted(true);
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

    /** 圆角卡片面板，支持实线或虚线边框。 */
    public static final class RoundedPanel extends JPanel {
        private final int radius;
        private Color fillColor;
        private Color borderColor;
        private final boolean dashed;

        public RoundedPanel(LayoutManager layout, int radius, Color fillColor, Color borderColor,
                            boolean dashed) {
            super(layout);
            this.radius = radius;
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            this.dashed = dashed;
            setOpaque(false);
        }

        public void setFillColor(Color fillColor) {
            this.fillColor = fillColor;
            repaint();
        }

        public void setBorderColor(Color borderColor) {
            this.borderColor = borderColor;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double w = Math.max(0, getWidth() - 1);
                double h = Math.max(0, getHeight() - 1);
                double arc = Math.min(radius, Math.min(w, h));
                RoundRectangle2D shape = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, arc, arc);
                if (fillColor != null) {
                    g.setColor(fillColor);
                    g.fill(shape);
                }
                if (borderColor != null) {
                    g.setColor(borderColor);
                    if (dashed) {
                        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                                10f, new float[]{6f, 5f}, 0f));
                    } else {
                        g.setStroke(new BasicStroke(1f));
                    }
                    g.draw(shape);
                }
            } finally {
                g.dispose();
            }
            super.paintComponent(g0);
        }
    }

    /** 宽度自动匹配 JScrollPane 视口的面板，彻底消除页面横向溢出与裁切。 */
    public static final class ScrollablePanel extends JPanel implements Scrollable {
        public ScrollablePanel(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 20;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return orientation == SwingConstants.VERTICAL ? Math.max(60, visibleRect.height - 40) : 60;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
