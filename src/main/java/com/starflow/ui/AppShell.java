package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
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

import com.starflow.ui.component.UIComponents;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/** 窗口主壳层：使用系统原生标题栏，左侧可拖拽宽度的折叠导航（含品牌与 AI 占位）+ 状态栏。 */
public final class AppShell extends JPanel {
    private static final int DEFAULT_EXPANDED_WIDTH = 248;
    private static final int COLLAPSED_WIDTH = 72;
    private static final int MIN_EXPANDED_WIDTH = 180;
    private static final double MAX_WIDTH_RATIO = 0.35;

    private final JPanel sidebar = new JPanel(new BorderLayout());
    private final JPanel sidebarHeader = new JPanel(new BorderLayout());
    private final JPanel brandPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
    private final JPanel navigation = new JPanel();
    private final Map<PageId, JButton> buttons = new EnumMap<>(PageId.class);
    private final Map<PageId, String> buttonIcons = new EnumMap<>(PageId.class);
    private final JLabel status = new JLabel(" ");
    private final JFrame frame;
    private JButton collapseButton;
    private JButton aiButton;
    private Consumer<PageId> navigationHandler = ignored -> { };
    private Consumer<Boolean> collapseHandler = ignored -> { };
    private boolean collapsed;
    private int expandedWidth = DEFAULT_EXPANDED_WIDTH;
    private PageId selectedPage = PageId.ENTRY;

    public AppShell(JFrame frame, JPanel pages) {
        super(new BorderLayout());
        this.frame = Objects.requireNonNull(frame, "frame");
        setBackground(UiTokens.APP_BG);

        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(UiTokens.APP_BG);
        workspace.add(sidebar(), BorderLayout.WEST);
        workspace.add(pages, BorderLayout.CENTER);
        add(workspace, BorderLayout.CENTER);

        status.setOpaque(true);
        status.setBackground(UiTokens.APP_BG);
        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(5, 16, 5, 16)));
        status.setForeground(UiTokens.TEXT_TERTIARY);
        status.setFont(UiTokens.uiFont(11, Font.PLAIN));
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
        applySidebarVisualState();
    }

    private void applySidebarVisualState() {
        int targetWidth = collapsed ? COLLAPSED_WIDTH : clampExpandedWidth(expandedWidth);
        sidebar.setPreferredSize(new Dimension(targetWidth, 0));
        brandPanel.setVisible(!collapsed);
        if (collapseButton != null) {
            collapseButton.setIcon(IconLoader.load(collapsed ? "expand" : "collapse", 18,
                    UiTokens.TEXT_SECONDARY));
            collapseButton.setToolTipText(collapsed ? "展开左侧导航" : "折叠左侧导航");
        }
        sidebarHeader.removeAll();
        if (collapsed) {
            sidebarHeader.add(collapseButton, BorderLayout.CENTER);
        } else {
            sidebarHeader.add(brandPanel, BorderLayout.WEST);
            sidebarHeader.add(collapseButton, BorderLayout.EAST);
        }
        for (JButton button : buttons.values()) {
            button.setText(collapsed ? "" : (String) button.getClientProperty("label"));
            button.setToolTipText((String) button.getClientProperty("label"));
            button.setHorizontalAlignment(collapsed ? SwingConstants.CENTER : SwingConstants.LEFT);
            button.setMargin(new Insets(10, collapsed ? 0 : 12, 10, collapsed ? 0 : 12));
        }
        if (aiButton != null) {
            aiButton.setText(collapsed ? ""
                    : "<html><b>AI 建议</b><br><span style='font-size:10px;color:#86868B'>后续功能</span></html>");
            aiButton.setHorizontalAlignment(collapsed ? SwingConstants.CENTER : SwingConstants.LEFT);
            aiButton.setBorder(BorderFactory.createEmptyBorder(8, collapsed ? 0 : 12, 8, collapsed ? 0 : 12));
        }
        sidebar.revalidate();
        sidebar.repaint();
        revalidate();
    }

    private int clampExpandedWidth(int desired) {
        int windowWidth = getWidth() > 0 ? getWidth() : frame.getWidth();
        int maxAllowed = windowWidth > 0
                ? Math.max(DEFAULT_EXPANDED_WIDTH, (int) Math.floor(windowWidth * MAX_WIDTH_RATIO))
                : 480;
        return Math.max(MIN_EXPANDED_WIDTH, Math.min(desired, maxAllowed));
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setSelected(PageId pageId) {
        selectedPage = pageId;
        buttons.forEach((id, button) -> {
            boolean selected = id == pageId;
            String icon = buttonIcons.get(id);
            button.setIcon(IconLoader.load(icon, 18, selected ? UiTokens.BRAND : UiTokens.TEXT_SECONDARY));
            button.setFont(UiTokens.uiFont(14, selected ? Font.BOLD : Font.PLAIN));
            button.setBackground(selected ? UiTokens.BRAND_SOFT : UiTokens.SIDEBAR_BG);
            button.setForeground(selected ? UiTokens.BRAND : UiTokens.TEXT_SECONDARY);
            button.putClientProperty("FlatLaf.style", selected
                    ? "arc: 11; background: #EAF3FF; foreground: #0071E3; borderColor: #D0E4FF;"
                            + " borderWidth: 1; hoverBackground: #E1EEFF"
                    : "arc: 11; background: #F9F9FB; foreground: #6E6E73; borderWidth: 0;"
                            + " hoverBackground: #EFEFF2; hoverForeground: #1D1D1F");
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

    private JPanel sidebar() {
        sidebar.setBackground(UiTokens.SIDEBAR_BG);
        sidebar.setPreferredSize(new Dimension(expandedWidth, 0));

        // 品牌区域（从原模拟顶栏迁移至左侧边栏顶部折叠按钮左侧）
        brandPanel.setOpaque(false);
        JLabel star = new JLabel(UIComponents.brandStarIcon(16, UiTokens.BRAND));
        JLabel name = new JLabel("星记");
        name.setFont(UiTokens.uiFont(15, Font.BOLD));
        name.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel english = new JLabel("StarFlow");
        english.setFont(UiTokens.uiFont(12, Font.PLAIN));
        english.setForeground(UiTokens.TEXT_SECONDARY);
        brandPanel.add(star);
        brandPanel.add(name);
        brandPanel.add(english);
        brandPanel.add(UIComponents.meteorTrail());

        collapseButton = new JButton(IconLoader.load("collapse", 18, UiTokens.TEXT_SECONDARY));
        collapseButton.setToolTipText("折叠左侧导航");
        collapseButton.setFocusable(true);
        collapseButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        collapseButton.setPreferredSize(new Dimension(34, 34));
        collapseButton.putClientProperty("FlatLaf.style",
                "arc: 9; background: null; borderWidth: 0; hoverBackground: #EFEFF2");
        collapseButton.addActionListener(event -> {
            setCollapsed(!collapsed);
            collapseHandler.accept(collapsed);
        });

        sidebarHeader.setOpaque(false);
        sidebarHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(10, 12, 0, 10),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                        BorderFactory.createEmptyBorder(0, 0, 10, 0))));
        sidebarHeader.add(brandPanel, BorderLayout.WEST);
        sidebarHeader.add(collapseButton, BorderLayout.EAST);

        JPanel mainInner = new JPanel(new BorderLayout());
        mainInner.setOpaque(false);
        mainInner.add(sidebarHeader, BorderLayout.NORTH);

        navigation.setOpaque(false);
        navigation.setLayout(new BoxLayout(navigation, BoxLayout.Y_AXIS));
        navigation.setBorder(BorderFactory.createEmptyBorder(12, 12, 14, 12));
        addNavigation(PageId.ENTRY, "plus", "记一笔");
        addNavigation(PageId.BILLS, "list", "账单详细");
        addNavigation(PageId.IMPORT, "upload", "导入账单");
        navigation.add(Box.createVerticalGlue());

        JPanel footerWrap = new JPanel(new BorderLayout());
        footerWrap.setOpaque(false);
        footerWrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        footerWrap.setAlignmentX(Component.LEFT_ALIGNMENT);
        footerWrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));

        JPanel aiContainer = UIComponents.roundedBox(new BorderLayout(), 11,
                new Color(0xFFFFFF), UiTokens.BORDER_STRONG, true, new Insets(0, 0, 0, 0));
        aiButton = new JButton("<html><b>AI 建议</b><br><span style='font-size:10px;color:#86868B'>后续功能</span></html>");
        aiButton.setIcon(IconLoader.load("sparkles", 18, UiTokens.TEXT_SECONDARY));
        aiButton.setIconTextGap(11);
        aiButton.setToolTipText("AI 建议 / 后续功能 / 当前尚未开放");
        aiButton.setHorizontalAlignment(SwingConstants.LEFT);
        aiButton.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        aiButton.setFont(UiTokens.uiFont(13, Font.PLAIN));
        aiButton.setForeground(UiTokens.TEXT_SECONDARY);
        aiButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        aiButton.setContentAreaFilled(false);
        aiButton.setFocusable(true);
        aiButton.addActionListener(event -> showAiInfo(aiButton));
        aiButton.addMouseListener(new MouseAdapter() {
            private final Timer timer = new Timer(150, event -> showAiPopup(aiButton));
            { timer.setRepeats(false); }
            @Override public void mouseEntered(MouseEvent event) { if (collapsed) timer.restart(); }
            @Override public void mouseExited(MouseEvent event) { timer.stop(); }
        });
        aiContainer.add(aiButton, BorderLayout.CENTER);
        footerWrap.add(aiContainer, BorderLayout.CENTER);
        navigation.add(footerWrap);
        mainInner.add(navigation, BorderLayout.CENTER);

        sidebar.add(mainInner, BorderLayout.CENTER);
        sidebar.add(createResizeHandle(), BorderLayout.EAST);
        setSelected(selectedPage);
        return sidebar;
    }

    private JPanel createResizeHandle() {
        JPanel handle = new JPanel();
        handle.setPreferredSize(new Dimension(5, 0));
        handle.setOpaque(true);
        handle.setBackground(UiTokens.SIDEBAR_BG);
        handle.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UiTokens.BORDER));
        handle.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
        handle.setToolTipText("拖动调整左侧栏宽度");
        MouseAdapter resizer = new MouseAdapter() {
            private int startX;
            private int startWidth;
            private boolean dragging;

            @Override
            public void mouseEntered(MouseEvent event) {
                handle.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 2, UiTokens.BRAND_BORDER));
            }

            @Override
            public void mouseExited(MouseEvent event) {
                if (!dragging) {
                    handle.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UiTokens.BORDER));
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                dragging = true;
                startX = event.getXOnScreen();
                startWidth = sidebar.getWidth();
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                if (!dragging) {
                    return;
                }
                int delta = event.getXOnScreen() - startX;
                int rawWidth = startWidth + delta;
                int windowWidth = getWidth() > 0 ? getWidth() : frame.getWidth();
                int maxAllowed = windowWidth > 0
                        ? Math.max(DEFAULT_EXPANDED_WIDTH, (int) Math.floor(windowWidth * MAX_WIDTH_RATIO))
                        : 480;
                if (rawWidth <= 110) {
                    if (!collapsed) {
                        collapsed = true;
                        applySidebarVisualState();
                        collapseHandler.accept(true);
                    }
                } else {
                    int clamped = Math.max(MIN_EXPANDED_WIDTH, Math.min(rawWidth, maxAllowed));
                    expandedWidth = clamped;
                    if (collapsed) {
                        collapsed = false;
                        applySidebarVisualState();
                        collapseHandler.accept(false);
                    } else {
                        sidebar.setPreferredSize(new Dimension(clamped, 0));
                        sidebar.revalidate();
                        AppShell.this.revalidate();
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                dragging = false;
                handle.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UiTokens.BORDER));
            }
        };
        handle.addMouseListener(resizer);
        handle.addMouseMotionListener(resizer);
        return handle;
    }

    private void addNavigation(PageId pageId, String icon, String label) {
        JButton button = new JButton(label, IconLoader.load(icon, 18, UiTokens.TEXT_SECONDARY));
        button.putClientProperty("pageId", pageId);
        button.putClientProperty("label", label);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIconTextGap(11);
        button.setFont(UiTokens.uiFont(14, Font.PLAIN));
        button.setMargin(new Insets(10, 12, 10, 12));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        button.setPreferredSize(new Dimension(224, 44));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBackground(UiTokens.SIDEBAR_BG);
        button.setForeground(UiTokens.TEXT_SECONDARY);
        button.setContentAreaFilled(true);
        button.setFocusable(true);
        button.addActionListener(event -> navigationHandler.accept(pageId));
        navigation.add(button);
        navigation.add(Box.createVerticalStrut(5));
        buttons.put(pageId, button);
        buttonIcons.put(pageId, icon);
    }

    private void showAiInfo(Component owner) {
        javax.swing.JOptionPane.showMessageDialog(owner,
                "AI 建议为后续功能，当前尚未开放。不展示虚构建议内容。",
                "AI 建议", javax.swing.JOptionPane.INFORMATION_MESSAGE);
    }

    private void showAiPopup(Component owner) {
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER_STRONG),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        JPanel content = new JPanel(new GridLayout(0, 1, 0, 4));
        content.setOpaque(false);
        JLabel title = new JLabel("AI 建议");
        title.setFont(UiTokens.uiFont(14, Font.BOLD));
        content.add(title);
        JLabel badge = new JLabel("后续功能 · 当前尚未开放");
        badge.setFont(UiTokens.uiFont(11, Font.BOLD));
        badge.setForeground(UiTokens.BRAND);
        content.add(badge);
        JLabel desc = new JLabel("第一版未接入模型，不展示虚构建议内容。");
        desc.setFont(UiTokens.uiFont(12, Font.PLAIN));
        desc.setForeground(UiTokens.TEXT_SECONDARY);
        content.add(desc);
        popup.add(content);
        popup.show(owner, owner.getWidth() + 10, -24);
    }
}
