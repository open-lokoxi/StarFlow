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

import com.starflow.application.commit.DataChanged;
import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.entry.EntryService;
import com.starflow.application.entry.UnavailableEntryService;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.model.AppSnapshot;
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
    private final SwingDataChangedDispatcher dataChangedDispatcher;
    private AppSnapshot currentSnapshot;
    private String currentPage = ENTRY_PAGE;
    private boolean closePending;
    private boolean disposed;
    private Runnable windowDisposedAction = () -> { };

    public StarFlowWindow(String dataDirectory, AppContext context) {
        this(new AppPaths(Path.of(dataDirectory)), context, new UnavailableEntryService(), null, null);
    }

    public StarFlowWindow(String dataDirectory, AppContext context, EntryService entryService) {
        this(new AppPaths(Path.of(dataDirectory)), context, entryService, null, null);
    }

    public StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                          EntryDraftService draftService) {
        this(paths, context, entryService, draftService, null);
    }

    public StarFlowWindow(String dataDirectory, AppContext context, EntryService entryService,
                          EntryDraftService draftService) {
        this(new AppPaths(Path.of(dataDirectory)), context, entryService, draftService, null);
    }

    StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                   IntSupplier draftActionChooser) {
        this(paths, context, entryService, null, draftActionChooser);
    }

    StarFlowWindow(AppPaths paths, AppContext context, EntryService entryService,
                   EntryDraftService draftService, IntSupplier draftActionChooser) {
        requireEventDispatchThread();
        Objects.requireNonNull(context, "context");
        this.draftActionChooser = draftActionChooser;
        dataChangedDispatcher = new SwingDataChangedDispatcher(this::applyDataChanged);
        currentSnapshot = context.snapshot();
        frame = new JFrame("星记 StarFlow");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(900, 600));

        JPanel navigation = new JPanel(new BorderLayout(0, 20));
        navigation.setBorder(BorderFactory.createEmptyBorder(20, 16, 20, 16));
        navigation.add(new JLabel("星记 StarFlow"), BorderLayout.NORTH);

        JPanel navigationButtons = new JPanel(new GridLayout(3, 1, 0, 8));
        entryView = new EntryView(context.clock(), entryService, draftService);
        navigationController = new EntryNavigationController(entryView, this::draftAction);
        entryView.setOperationFinishedAction(this::resumePendingClose);
        entryView.loadPersistedDraft();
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

        status.setText(entryPageStatus(currentSnapshot));
        status.setToolTipText("当前数据目录：" + paths.dataDirectory());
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

    /**
     * 返回窗口长期使用的数据变更监听器。调用方负责注册，并在窗口销毁时注销。
     */
    public DataChangedListener dataChangedListener() {
        requireEventDispatchThread();
        return dataChangedDispatcher;
    }

    /**
     * 设置受控销毁时的清理动作。动作在 EDT 分发器停用后、页面与窗口资源释放前执行。
     */
    public void setWindowDisposedAction(Runnable action) {
        requireEventDispatchThread();
        if (disposed) {
            throw new IllegalStateException("窗口已销毁，不能继续设置清理动作。");
        }
        windowDisposedAction = Objects.requireNonNull(action, "action");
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
            if (ENTRY_PAGE.equals(currentPage)) {
                EntryNavigationController.LeaveDecision decision = navigationController.requestLeave();
                switch (decision) {
                    case PROCEED -> showPage(pageId);
                    case SAVE -> {
                        restoreNavigationSelection();
                        entryView.saveDraft(saved -> {
                            if (saved) {
                                showPage(pageId);
                            }
                        });
                    }
                    case DISCARD -> {
                        restoreNavigationSelection();
                        entryView.discardDraft(discarded -> {
                            if (discarded) {
                                showPage(pageId);
                            }
                        });
                    }
                    case CANCEL -> restoreNavigationSelection();
                    case BUSY -> {
                        status.setText("草稿或账单正在处理中，请等待完成后再切换页面。");
                        restoreNavigationSelection();
                    }
                    case CLEANUP_REQUIRED -> {
                        status.setText("账单已保存，但草稿尚未清理；请先重试清理。");
                        restoreNavigationSelection();
                    }
                }
                return decision == EntryNavigationController.LeaveDecision.PROCEED;
            }
        }
        showPage(pageId);
        return true;
    }

    private void showPage(String pageId) {
        pageLayout.show(pages, pageId);
        updateStatus(pageId);
        currentPage = pageId;
        selectNavigation(pageId);
    }

    protected int draftAction() {
        if (draftActionChooser != null) {
            return draftActionChooser.getAsInt();
        }
        Object[] options = {"保存", "不保存"};
        return JOptionPane.showOptionDialog(frame,
                "当前有未完成的记账草稿，是否保存草稿？", "是否保存草稿",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[0]);
    }

    private boolean requestClose() {
        requireEventDispatchThread();
        if (entryView.isBusy()) {
            if (closePending) {
                return false;
            }
            closePending = true;
            status.setText("正在处理草稿或账单；操作完成后将继续关闭流程。");
            return false;
        }
        if (entryView.hasUnresolvedDraftCleanup()) {
            status.setText("账单已保存，但草稿尚未清理；请先重试清理后再退出。");
            return false;
        }
        EntryNavigationController.LeaveDecision decision = navigationController.requestLeave();
        switch (decision) {
            case PROCEED -> disposeWindow();
            case SAVE -> entryView.saveDraft(saved -> {
                if (saved) {
                    disposeWindow();
                }
            });
            case DISCARD -> entryView.discardDraft(discarded -> {
                if (discarded) {
                    disposeWindow();
                }
            });
            case CANCEL -> { }
            case BUSY -> status.setText("草稿或账单正在处理中，请稍后再退出。");
            case CLEANUP_REQUIRED -> status.setText("账单已保存，但草稿尚未清理；请先重试清理后再退出。");
        }
        return decision == EntryNavigationController.LeaveDecision.PROCEED;
    }

    private void resumePendingClose() {
        requireEventDispatchThread();
        if (!closePending) {
            return;
        }
        closePending = false;
        requestClose();
    }

    private void disposeWindow() {
        if (disposed) {
            return;
        }
        closePending = false;
        disposed = true;
        dataChangedDispatcher.dispose();
        try {
            windowDisposedAction.run();
        } finally {
            entryView.dispose();
            frame.dispose();
        }
    }

    private void restoreNavigationSelection() {
        for (var button : java.util.Collections.list(navigationGroup.getElements())) {
            button.setSelected(currentPageLabelMatches(button.getText()));
        }
    }

    private void selectNavigation(String pageId) {
        for (var button : java.util.Collections.list(navigationGroup.getElements())) {
            boolean selected = switch (pageId) {
                case ENTRY_PAGE -> "记一笔".equals(button.getText());
                case "BILLS" -> "账单详细".equals(button.getText());
                case "IMPORT" -> "导入账单".equals(button.getText());
                default -> false;
            };
            button.setSelected(selected);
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
            case ENTRY_PAGE -> status.setText(entryPageStatus(currentSnapshot));
            case "BILLS" -> status.setText("账单详细页面待统计与查询服务接入；当前账本 revision "
                    + currentSnapshot.revision() + "。");
            case "IMPORT" -> status.setText("导入页面待格式规则确认；当前无导入能力。当前账本 revision "
                    + currentSnapshot.revision() + "。");
            default -> throw new IllegalArgumentException("未知页面：" + pageId);
        }
    }

    private void applyDataChanged(DataChanged event) {
        requireEventDispatchThread();
        if (disposed || event.newRevision() <= currentSnapshot.revision()) {
            return;
        }
        currentSnapshot = event.snapshot();
        updateStatus(currentPage);
    }

    private static String entryPageStatus(AppSnapshot snapshot) {
        return "已装配 " + snapshot.data().categories().size()
                + " 个分类；用户明确保存的草稿可在下次进入记一笔时恢复。当前账本 revision "
                + snapshot.revision() + "。";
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
