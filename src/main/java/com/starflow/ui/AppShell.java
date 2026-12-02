package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import javax.swing.Timer;

import com.starflow.ui.navigation.PageId;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/** Windows 风格壳层：自绘标题栏、三项折叠导航、AI 占位和状态栏。 */
public final class AppShell extends JPanel {
    private static final int EXPANDED_WIDTH = 252;
    private static final int COLLAPSED_WIDTH = 72;
    private final JPanel sidebar = new JPanel(new BorderLayout());
    private final JPanel navigation = new JPanel();
    private final Map<PageId, JButton> buttons = new EnumMap<>(PageId.class);
    private final JLabel status = new JLabel(" ");
    private final JFrame frame;
    private Consumer<PageId> navigationHandler = ignored -> { };
    private Consumer<Boolean> collapseHandler = ignored -> { };
    private boolean collapsed;

    public AppShell(JFrame frame, JPanel pages) {
        super(new BorderLayout());
        this.frame = Objects.requireNonNull(frame, "frame");
        setBackground(UiTokens.APP_BG);
        add(createTitleBar(), BorderLayout.NORTH);
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(UiTokens.APP_BG);
        workspace.add(sidebar(), BorderLayout.WEST);
        workspace.add(pages, BorderLayout.CENTER);
        add(workspace, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        status.setForeground(UiTokens.TEXT_SECONDARY);
        status.setFont(UiTokens.uiFont(12, Font.PLAIN));
        add(status, BorderLayout.SOUTH);
    }

    public void setNavigationHandler(Consumer<PageId> navigationHandler) {
        this.navigationHandler = Objects.requireNonNull(navigationHandler);
    }

    public void setCollapseHandler(Consumer<Boolean> collapseHandler) {
        this.collapseHandler = Objects.requireNonNull(collapseHandler);
    }

    public void setCollapsed(boolean collapsed) {
        if (this.collapsed == collapsed) {
            return;
        }
        this.collapsed = collapsed;
        sidebar.setPreferredSize(new Dimension(collapsed ? COLLAPSED_WIDTH : EXPANDED_WIDTH, 0));
        for (JButton button : buttons.values()) {
            button.setText(collapsed ? "" : (String) button.getClientProperty("label"));
            button.setToolTipText((String) button.getClientProperty("label"));
            button.setHorizontalAlignment(collapsed ? SwingConstants.CENTER : SwingConstants.LEFT);
        }
        sidebar.revalidate();
        sidebar.repaint();
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setSelected(PageId pageId) {
        buttons.forEach((id, button) -> {
            boolean selected = id == pageId;
            button.setBackground(selected ? UiTokens.BRAND_SOFT : UiTokens.SIDEBAR_BG);
            button.setForeground(selected ? UiTokens.BRAND : UiTokens.TEXT_PRIMARY);
        });
    }

    public void setStatus(String text) {
        status.setText(text == null ? " " : text);
    }

    public void setStatusToolTip(String text) {
        status.setToolTipText(text);
    }

    public JButton navigationButtonForTest(PageId pageId) {
        return buttons.get(pageId);
    }

    private JPanel createTitleBar() {
        JPanel title = new JPanel(new BorderLayout());
        title.setBackground(Color.WHITE);
        title.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(0, 14, 0, 0)));
        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        brand.setOpaque(false);
        JLabel star = new JLabel("✦");
        star.setForeground(UiTokens.BRAND);
        star.setFont(UiTokens.uiFont(18, Font.PLAIN));
        JLabel name = new JLabel("星记");
        name.setFont(UiTokens.uiFont(13, Font.BOLD));
        name.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel english = new JLabel("StarFlow");
        english.setForeground(UiTokens.TEXT_SECONDARY);
        brand.add(star);
        brand.add(name);
        brand.add(english);
        JPanel drag = new JPanel(new BorderLayout());
        drag.setOpaque(false);
        drag.add(brand, BorderLayout.WEST);
        installWindowDrag(drag);
        title.add(drag, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(windowButton("min", "最小化", event -> frame.setState(JFrame.ICONIFIED), false));
        controls.add(windowButton("max", "最大化或还原", event -> toggleMaximized(), false));
        controls.add(windowButton("close", "关闭", event -> frame.dispatchEvent(
                new java.awt.event.WindowEvent(frame, java.awt.event.WindowEvent.WINDOW_CLOSING)), true));
        title.add(controls, BorderLayout.EAST);
        title.setPreferredSize(new Dimension(0, UiTokens.TITLE_BAR_HEIGHT));
        return title;
    }

    private JButton windowButton(String icon, String tooltip, java.awt.event.ActionListener action,
                                 boolean close) {
        JButton button = new JButton(IconLoader.load(icon, 14, UiTokens.TEXT_PRIMARY));
        button.setToolTipText(tooltip);
        button.setFocusable(true);
        button.setPreferredSize(new Dimension(46, UiTokens.TITLE_BAR_HEIGHT));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setContentAreaFilled(false);
        button.setOpaque(true);
        button.setBackground(UiTokens.ELEVATED_BG);
        button.addActionListener(action);
        button.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) {
                button.setBackground(close ? new Color(0xFDECEA) : UiTokens.APP_BG);
            }
            @Override public void mouseExited(MouseEvent event) {
                button.setBackground(UiTokens.ELEVATED_BG);
            }
        });
        return button;
    }

    private void toggleMaximized() {
        if ((frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0) {
            frame.setExtendedState(JFrame.NORMAL);
        } else {
            frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        }
    }

    private void installWindowDrag(JPanel drag) {
        MouseAdapter adapter = new MouseAdapter() {
            private java.awt.Point origin;
            @Override public void mousePressed(MouseEvent event) {
                origin = event.getPoint();
            }
            @Override public void mouseDragged(MouseEvent event) {
                if (origin != null) {
                    java.awt.Point location = event.getLocationOnScreen();
                    frame.setLocation(location.x - origin.x, location.y - origin.y);
                }
            }
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    toggleMaximized();
                }
            }
        };
        drag.addMouseListener(adapter);
        drag.addMouseMotionListener(adapter);
    }

    private JPanel sidebar() {
        sidebar.setBackground(UiTokens.SIDEBAR_BG);
        sidebar.setPreferredSize(new Dimension(EXPANDED_WIDTH, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UiTokens.BORDER));
        JButton collapse = new JButton(IconLoader.load("collapse", 18, UiTokens.TEXT_SECONDARY));
        collapse.setToolTipText("折叠左侧导航");
        collapse.setFocusable(true);
        collapse.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        collapse.setContentAreaFilled(false);
        collapse.setHorizontalAlignment(SwingConstants.RIGHT);
        collapse.addActionListener(event -> {
            setCollapsed(!collapsed);
            collapse.setIcon(IconLoader.load(collapsed ? "expand" : "collapse", 18,
                    UiTokens.TEXT_SECONDARY));
            collapse.setToolTipText(collapsed ? "展开左侧导航" : "折叠左侧导航");
            collapseHandler.accept(collapsed);
        });
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(collapse, BorderLayout.EAST);
        sidebar.add(header, BorderLayout.NORTH);

        navigation.setOpaque(false);
        navigation.setLayout(new BoxLayout(navigation, BoxLayout.Y_AXIS));
        navigation.add(Box.createVerticalStrut(18));
        navigation.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        addNavigation(PageId.ENTRY, "plus", "记一笔");
        addNavigation(PageId.BILLS, "list", "账单详细");
        addNavigation(PageId.IMPORT, "upload", "导入账单");
        navigation.add(Box.createVerticalGlue());
        JButton ai = new JButton("AI 建议");
        ai.setIcon(IconLoader.load("sparkles", 18, UiTokens.TEXT_SECONDARY));
        ai.setToolTipText("AI 建议 / 后续功能 / 当前尚未开放");
        ai.setHorizontalAlignment(SwingConstants.LEFT);
        ai.setBorder(BorderFactory.createEmptyBorder(11, 14, 11, 14));
        ai.setFont(UiTokens.uiFont(14, Font.PLAIN));
        ai.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        ai.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        ai.setContentAreaFilled(false);
        ai.setFocusable(true);
        ai.addActionListener(event -> showAiInfo(ai));
        ai.addMouseListener(new MouseAdapter() {
            private final Timer timer = new Timer(150, event -> showAiPopup(ai));
            { timer.setRepeats(false); }
            @Override public void mouseEntered(MouseEvent event) { if (collapsed) timer.restart(); }
            @Override public void mouseExited(MouseEvent event) { timer.stop(); }
        });
        navigation.add(ai);
        navigation.add(Box.createVerticalStrut(14));
        sidebar.add(navigation, BorderLayout.CENTER);
        return sidebar;
    }

    private void addNavigation(PageId pageId, String icon, String label) {
        JButton button = new JButton(label, IconLoader.load(icon, 18, UiTokens.TEXT_PRIMARY));
        button.putClientProperty("pageId", pageId);
        button.putClientProperty("label", label);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIconTextGap(12);
        button.setFont(UiTokens.uiFont(14, Font.PLAIN));
        button.setBorder(BorderFactory.createEmptyBorder(11, 14, 11, 14));
        button.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        button.setBackground(UiTokens.SIDEBAR_BG);
        button.setForeground(UiTokens.TEXT_PRIMARY);
        button.setContentAreaFilled(true);
        button.setFocusable(true);
        button.addActionListener(event -> navigationHandler.accept(pageId));
        navigation.add(button);
        navigation.add(Box.createVerticalStrut(6));
        buttons.put(pageId, button);
    }

    private void showAiInfo(java.awt.Component owner) {
        javax.swing.JOptionPane.showMessageDialog(owner,
                "AI 建议为后续功能，当前尚未开放。不展示虚构建议内容。",
                "AI 建议", javax.swing.JOptionPane.INFORMATION_MESSAGE);
    }

    private void showAiPopup(java.awt.Component owner) {
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));
        JPanel content = new JPanel(new GridLayout(0, 1, 0, 4));
        content.add(new JLabel("AI 建议"));
        content.add(new JLabel("后续功能"));
        JLabel disabled = new JLabel("当前尚未开放");
        disabled.setForeground(UiTokens.TEXT_SECONDARY);
        content.add(disabled);
        popup.add(content);
        popup.show(owner, owner.getWidth() + 8, 0);
    }
}
