package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagLayout;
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

import com.starflow.ui.component.UIComponents;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/** Windows 风格壳层：自绘标题栏、三项折叠导航、AI 占位和状态栏。 */
public final class AppShell extends JPanel {
    private static final int EXPANDED_WIDTH = 248;
    private static final int COLLAPSED_WIDTH = 72;
    private final JPanel sidebar = new JPanel(new BorderLayout());
    private final JPanel navigation = new JPanel();
    private final Map<PageId, JButton> buttons = new EnumMap<>(PageId.class);
    private final Map<PageId, String> buttonIcons = new EnumMap<>(PageId.class);
    private final JLabel status = new JLabel(" ");
    private final JFrame frame;
    private JButton aiButton;
    private Consumer<PageId> navigationHandler = ignored -> { };
    private Consumer<Boolean> collapseHandler = ignored -> { };
    private boolean collapsed;
    private PageId selectedPage = PageId.ENTRY;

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
        sidebar.setPreferredSize(new Dimension(collapsed ? COLLAPSED_WIDTH : EXPANDED_WIDTH, 0));
        for (JButton button : buttons.values()) {
            button.setText(collapsed ? "" : (String) button.getClientProperty("label"));
            button.setToolTipText((String) button.getClientProperty("label"));
            button.setHorizontalAlignment(collapsed ? SwingConstants.CENTER : SwingConstants.LEFT);
            button.setMargin(new java.awt.Insets(10, collapsed ? 0 : 12, 10, collapsed ? 0 : 12));
        }
        if (aiButton != null) {
            aiButton.setText(collapsed ? "" : "<html><b>AI 建议</b><br><span style='font-size:10px;color:#86868B'>后续功能</span></html>");
            aiButton.setHorizontalAlignment(collapsed ? SwingConstants.CENTER : SwingConstants.LEFT);
            aiButton.setBorder(BorderFactory.createEmptyBorder(8, collapsed ? 0 : 12, 8, collapsed ? 0 : 12));
        }
        sidebar.revalidate();
        sidebar.repaint();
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

    private JPanel createTitleBar() {
        JPanel title = new JPanel(new BorderLayout());
        title.setBackground(new Color(0xFAFAFC));
        title.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(0, 18, 0, 0)));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        brand.setOpaque(false);
        JLabel star = new JLabel(UIComponents.brandStarIcon(16, UiTokens.BRAND));
        JLabel name = new JLabel("星记");
        name.setFont(UiTokens.uiFont(15, Font.BOLD));
        name.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel english = new JLabel("StarFlow");
        english.setFont(UiTokens.uiFont(13, Font.PLAIN));
        english.setForeground(UiTokens.TEXT_SECONDARY);
        brand.add(star);
        brand.add(name);
        brand.add(english);
        brand.add(UIComponents.meteorTrail());

        JPanel brandCenter = new JPanel(new GridBagLayout());
        brandCenter.setOpaque(false);
        brandCenter.add(brand);

        JPanel drag = new JPanel(new BorderLayout());
        drag.setOpaque(false);
        drag.add(brandCenter, BorderLayout.WEST);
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
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setPreferredSize(new Dimension(46, UiTokens.TITLE_BAR_HEIGHT));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setContentAreaFilled(false);
        button.setOpaque(true);
        Color baseBg = new Color(0xFAFAFC);
        button.setBackground(baseBg);
        button.addActionListener(action);
        button.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) {
                button.setBackground(close ? new Color(0xFFE5E3) : new Color(0xECECEF));
                if (close) {
                    button.setIcon(IconLoader.load(icon, 14, UiTokens.ERROR));
                }
            }
            @Override public void mouseExited(MouseEvent event) {
                button.setBackground(baseBg);
                if (close) {
                    button.setIcon(IconLoader.load(icon, 14, UiTokens.TEXT_PRIMARY));
                }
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
        collapse.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        collapse.setPreferredSize(new Dimension(34, 34));
        collapse.putClientProperty("FlatLaf.style",
                "arc: 9; background: null; borderWidth: 0; hoverBackground: #EFEFF2");
        collapse.addActionListener(event -> {
            setCollapsed(!collapsed);
            collapse.setIcon(IconLoader.load(collapsed ? "expand" : "collapse", 18,
                    UiTokens.TEXT_SECONDARY));
            collapse.setToolTipText(collapsed ? "展开左侧导航" : "折叠左侧导航");
            collapseHandler.accept(collapsed);
        });
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(10, 12, 0, 12),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                        BorderFactory.createEmptyBorder(0, 0, 10, 0))));
        header.add(collapse, BorderLayout.EAST);
        sidebar.add(header, BorderLayout.NORTH);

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
                new Color(0xFFFFFF), UiTokens.BORDER_STRONG, true, new java.awt.Insets(0, 0, 0, 0));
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
        sidebar.add(navigation, BorderLayout.CENTER);
        setSelected(selectedPage);
        return sidebar;
    }

    private void addNavigation(PageId pageId, String icon, String label) {
        JButton button = new JButton(label, IconLoader.load(icon, 18, UiTokens.TEXT_SECONDARY));
        button.putClientProperty("pageId", pageId);
        button.putClientProperty("label", label);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIconTextGap(11);
        button.setFont(UiTokens.uiFont(14, Font.PLAIN));
        button.setMargin(new java.awt.Insets(10, 12, 10, 12));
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
