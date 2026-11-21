package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridLayout;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.bootstrap.AppContext;
import com.starflow.ui.entry.EntryView;

public final class StarFlowWindow {
    private final JFrame frame;
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pages = new JPanel(pageLayout);
    private final ButtonGroup navigationGroup = new ButtonGroup();
    private final JLabel status = new JLabel("", SwingConstants.CENTER);

    public StarFlowWindow(String dataDirectory, AppContext context) {
        requireEventDispatchThread();
        frame = new JFrame("星记 StarFlow");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(900, 600));

        JPanel navigation = new JPanel(new BorderLayout(0, 20));
        navigation.setBorder(BorderFactory.createEmptyBorder(20, 16, 20, 16));
        navigation.add(new JLabel("星记 StarFlow"), BorderLayout.NORTH);

        JPanel navigationButtons = new JPanel(new GridLayout(3, 1, 0, 8));
        EntryView entryView = new EntryView(context.clock());
        addPage(navigationButtons, "ENTRY", "记一笔", entryView, true);
        addPage(navigationButtons, "BILLS", "账单详细", placeholder(
                "统计图表、全年日历和账单列表待接入。"), false);
        addPage(navigationButtons, "IMPORT", "导入账单", placeholder(
                "等待确定导入格式；当前不支持导入。"), false);

        JPanel navigationBody = new JPanel(new BorderLayout());
        navigationBody.add(navigationButtons, BorderLayout.NORTH);
        navigation.add(navigationBody, BorderLayout.CENTER);
        navigation.add(new JLabel("AI 建议：功能待完善"), BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout());
        content.add(navigation, BorderLayout.WEST);
        content.add(pages, BorderLayout.CENTER);

        status.setText("已装配 " + context.snapshot().data().categories().size()
                + " 个默认分类；记一笔草稿仅在运行期保留。");
        status.setToolTipText("已解析的数据目录（尚未加载）：" + dataDirectory);
        status.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(status, BorderLayout.SOUTH);

        frame.setContentPane(content);
        frame.setSize(1000, 680);
        frame.setLocationRelativeTo(null);
        pageLayout.show(pages, "ENTRY");
    }

    public void show() {
        requireEventDispatchThread();
        frame.setVisible(true);
    }

    private void addPage(JPanel navigationButtons, String pageId, String title,
                         JPanel page, boolean selected) {
        pages.add(page, pageId);

        JToggleButton button = new JToggleButton(title, selected);
        button.addActionListener(event -> {
            pageLayout.show(pages, pageId);
            updateStatus(pageId);
        });
        navigationGroup.add(button);
        navigationButtons.add(button);
    }

    private void updateStatus(String pageId) {
        switch (pageId) {
            case "ENTRY" -> status.setText("记一笔草稿仅在运行期保留；尚未接入账本读写。");
            case "BILLS" -> status.setText("账单详细页面待统计与查询服务接入。");
            case "IMPORT" -> status.setText("导入页面待格式规则确认；当前无导入能力。");
            default -> throw new IllegalArgumentException("未知页面：" + pageId);
        }
    }

    private static JPanel placeholder(String description) {
        JPanel page = new JPanel(new BorderLayout(0, 16));
        page.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        page.add(new JLabel(description, SwingConstants.CENTER), BorderLayout.CENTER);
        return page;
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Swing 窗口必须在 EDT 上创建和更新。");
        }
    }
}
