package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.IntSupplier;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.entry.EntryService;
import com.starflow.application.entry.UnavailableEntryService;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.ui.entry.EntryView;

public final class StarFlowWindow {
    private static final String ENTRY_PAGE = "ENTRY";

    private final JFrame frame;
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pages = new JPanel(pageLayout);
    private final ButtonGroup navigationGroup = new ButtonGroup();
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final EntryView entryView;
    private final IntSupplier draftActionChooser;
    private final EntryNavigationController navigationController;
    private final String pageStatus;
    private String currentPage = ENTRY_PAGE;
    private boolean closePending;

    public StarFlowWindow(String dataDirectory, AppContext context) {
        this(new AppPaths(Path.of(dataDirectory)), context, new UnavailableEntryService(), null, null);
    }

    public StarFlowWindow(String dataDirectory, AppContext context, EntryService entryService) {
        this(new AppPaths(Path.of(dataDirectory)), context, entryService, null, null);
    }

    public StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                          EntryDraftStore draftStore) {
        this(paths, context, entryService, draftStore, null);
    }

    public StarFlowWindow(String dataDirectory, AppContext context, EntryService entryService,
                          EntryDraftStore draftStore) {
        this(new AppPaths(Path.of(dataDirectory)), context, entryService, draftStore, null);
    }

    StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                   IntSupplier draftActionChooser) {
        this(paths, context, entryService, null, draftActionChooser);
    }

    StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                   EntryDraftStore draftStore, IntSupplier draftActionChooser) {
        requireEventDispatchThread();
        Objects.requireNonNull(context, "context");
        this.draftActionChooser = draftActionChooser;
        frame = new JFrame("星记 StarFlow");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(900, 600));

        JPanel navigation = new JPanel(new BorderLayout(0, 20));
        navigation.setBorder(BorderFactory.createEmptyBorder(20, 16, 20, 16));
        navigation.add(new JLabel("星记 StarFlow"), BorderLayout.NORTH);

        JPanel navigationButtons = new JPanel(new GridLayout(3, 1, 0, 8));
        entryView = new EntryView(context.clock(), entryService, draftStore);
        entryView.loadPersistedDraft();
        navigationController = new EntryNavigationController(entryView, this::draftAction);
        addPage(navigationButtons, ENTRY_PAGE, "记一笔", entryView, true);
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

        pageStatus = "已装配 " + context.snapshot().data().categories().size()
                + " 个默认分类；记一笔草稿可在关闭时保存。";
        status.setText(pageStatus);
        status.setToolTipText("已解析的数据目录（账本尚未加载）：" + paths.dataDirectory());
        status.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(status, BorderLayout.SOUTH);

        frame.setContentPane(content);
        frame.setSize(1000, 680);
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestClose();
            }
        });
        pageLayout.show(pages, ENTRY_PAGE);
    }

    public void show() {
        requireEventDispatchThread();
        frame.setVisible(true);
    }

    EntryView entryViewForTest() {
        return entryView;
    }

    boolean requestCloseForTest() {
        requireEventDispatchThread();
        return requestClose();
    }

    boolean navigateForTest(String pageId) {
        requireEventDispatchThread();
        return navigate(pageId);
    }

    boolean isDisplayableForTest() {
        return frame.isDisplayable();
    }

    private void addPage(JPanel navigationButtons, String pageId, String title,
                         JPanel page, boolean selected) {
        pages.add(page, pageId);

        JToggleButton button = new JToggleButton(title, selected);
        button.addActionListener(event -> navigate(pageId));
        navigationGroup.add(button);
        navigationButtons.add(button);
    }

    private boolean navigate(String pageId) {
        requireEventDispatchThread();
        if (!currentPage.equals(pageId)) {
            if (entryView.isSubmitting()) {
                status.setText("正在保存账单；请等待保存完成后再切换页面。");
                restoreNavigationSelection();
                return false;
            }
            if (!confirmLeaveDraft()) {
                restoreNavigationSelection();
                return false;
            }
        }
        pageLayout.show(pages, pageId);
        updateStatus(pageId);
        currentPage = pageId;
        return true;
    }

    private boolean confirmLeaveDraft() {
        return navigationController.confirmLeaveDraft();
    }

    protected int draftAction() {
        if (draftActionChooser != null) {
            return draftActionChooser.getAsInt();
        }
        Object[] options = {"保存草稿", "丢弃草稿", "继续编辑"};
        return JOptionPane.showOptionDialog(frame,
                "记一笔草稿尚未保存，请选择处理方式。", "草稿尚未保存",
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[2]);
    }

    private boolean requestClose() {
        requireEventDispatchThread();
        if (entryView.isSubmitting()) {
            if (closePending) {
                return false;
            }
            closePending = true;
            status.setText("正在保存账单；保存完成后将关闭窗口。");
            entryView.setSubmissionFinishedAction(() -> {
                closePending = false;
                if (entryView.isSubmitting()) {
                    return;
                }
                requestClose();
            });
            return false;
        }
        if (!confirmLeaveDraft()) {
            return false;
        }
        entryView.dispose();
        frame.dispose();
        return true;
    }

    private void restoreNavigationSelection() {
        for (var button : java.util.Collections.list(navigationGroup.getElements())) {
            button.setSelected(currentPageLabelMatches(button.getText()));
        }
    }

    private boolean currentPageLabelMatches(String label) {
        return switch (currentPage) {
            case ENTRY_PAGE -> "记一笔".equals(label);
            case "BILLS" -> "账单详细".equals(label);
            case "IMPORT" -> "导入账单".equals(label);
            default -> false;
        };
    }

    private void updateStatus(String pageId) {
        switch (pageId) {
            case ENTRY_PAGE -> status.setText(pageStatus);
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
