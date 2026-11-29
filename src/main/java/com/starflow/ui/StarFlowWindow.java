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
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.bill.BillService;
import com.starflow.application.commit.DataChanged;
import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.ui.bills.BillsView;
import com.starflow.ui.entry.EntryPresenter;
import com.starflow.ui.entry.EntryView;
import com.starflow.ui.metadata.DisabledReferenceBanner;
import com.starflow.ui.metadata.MetadataSettingsView;
import com.starflow.ui.metadata.ReferenceCleanupView;
import com.starflow.ui.navigation.NavigationService;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.navigation.ReturnContext;

public final class StarFlowWindow {
    private final JFrame frame;
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pages = new JPanel(pageLayout);
    private final JPanel navigationButtons = new JPanel(new GridLayout(3, 1, 0, 8));
    private final ButtonGroup navigationGroup = new ButtonGroup();
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final NavigationService navigation = new NavigationService();
    private final EntryView entryView;
    private final MetadataSettingsView metadataView;
    private final BillsView billsView;
    private final DisabledReferenceBanner referenceBanner;
    private final IntSupplier draftActionChooser;
    private final IntSupplier editActionChooser;
    private final EntryNavigationController navigationController;
    private final SwingDataChangedDispatcher dataChangedDispatcher;
    private final MetadataUsageService usageService;
    private final BillService billService;
    private volatile AppSnapshot currentSnapshot;
    private ReturnContext<BillsView.BillsPageState> editingReturnContext;
    private JDialog cleanupDialog;
    private ReferenceCleanupView cleanupView;
    private boolean closePending;
    private boolean disposed;
    private Runnable windowDisposedAction = () -> { };

    public StarFlowWindow(String dataDirectory, AppContext context) {
        this(new AppPaths(Path.of(dataDirectory)), context, null, null, null, null, null, null, null);
    }

    public StarFlowWindow(AppPaths paths, AppContext context, EntryPresenter presenter,
                          EntryDraftService draftService, MetadataService metadataService,
                          MetadataUsageService usageService, BillService billService) {
        this(paths, context, presenter, draftService, metadataService, usageService, billService,
                null, null);
    }

    StarFlowWindow(AppPaths paths, AppContext context, EntryPresenter presenter,
                   EntryDraftService draftService, MetadataService metadataService,
                   MetadataUsageService usageService, BillService billService,
                   IntSupplier draftActionChooser, IntSupplier editActionChooser) {
        requireEventDispatchThread();
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(context, "context");
        this.currentSnapshot = context.snapshot();
        this.usageService = usageService;
        this.billService = billService;
        this.draftActionChooser = draftActionChooser;
        this.editActionChooser = editActionChooser;
        this.dataChangedDispatcher = new SwingDataChangedDispatcher(this::applyDataChanged);

        frame = new JFrame("星记 StarFlow");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(1000, 640));

        entryView = new EntryView(context.clock(), this::snapshot, presenter, draftService);
        entryView.setManageMetadataAction(this::openMetadataSettings);
        entryView.setSnapshotRefreshAction(this::refreshSnapshotViews);
        entryView.setOperationFinishedAction(this::resumePendingClose);
        entryView.setEditSavedAction(this::finishEditingBill);
        entryView.setEntrySavedAction(this::finishNewBill);
        navigationController = new EntryNavigationController(entryView,
                this::draftAction, this::editAction);

        metadataView = new MetadataSettingsView(this::snapshot, metadataService, usageService,
                this::backToEntry);
        billsView = new BillsView(this::snapshot, billService, this::startEditingBill);
        metadataView.setOperationFinishedAction(this::resumePendingClose);
        billsView.setOperationFinishedAction(this::resumePendingClose);
        referenceBanner = new DisabledReferenceBanner(usageService);
        referenceBanner.setOpenCleanupAction(this::openReferenceCleanup);

        JPanel navigationPanel = navigationPanel();
        JPanel content = new JPanel(new BorderLayout());
        content.add(navigationPanel, BorderLayout.WEST);
        content.add(pages, BorderLayout.CENTER);

        JPanel top = new JPanel(new BorderLayout());
        top.add(referenceBanner, BorderLayout.NORTH);
        top.add(content, BorderLayout.CENTER);
        frame.setContentPane(top);

        addPage(PageId.ENTRY, "记一笔", entryView, true);
        addPage(PageId.BILLS, "账单详细", billsView, true);
        addPage(PageId.IMPORT, "导入账单", placeholder(
                "导入格式、预览和批次结果仍等待 C/A 的服务契约；当前页面不猜测入账。"), true);
        addPage(PageId.ENTRY_SETTINGS, "分类与标签", metadataView, false);

        status.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        status.setToolTipText("当前数据目录：" + paths.dataDirectory());
        content.add(status, BorderLayout.SOUTH);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestClose();
            }
        });
        frame.setSize(1120, 720);
        frame.setLocationRelativeTo(null);
        showPage(PageId.ENTRY);
        entryView.loadPersistedDraft();
        referenceBanner.refresh();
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

    BillsView billsViewForTest() {
        return billsView;
    }

    MetadataSettingsView metadataViewForTest() {
        return metadataView;
    }

    PageId currentPageForTest() {
        return navigation.currentPage();
    }

    boolean requestCloseForTest() {
        requireEventDispatchThread();
        return requestClose();
    }

    boolean navigateForTest(PageId pageId) {
        requireEventDispatchThread();
        return navigatePrimary(pageId);
    }

    boolean isDisplayableForTest() {
        return frame.isDisplayable();
    }

    void disposeForTest() {
        requireEventDispatchThread();
        disposeWindow();
    }

    private JPanel navigationPanel() {
        JPanel navigation = new JPanel(new BorderLayout(0, 20));
        navigation.setBorder(BorderFactory.createEmptyBorder(20, 16, 20, 16));
        navigation.add(new JLabel("星记 StarFlow"), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout());
        body.add(navigationButtons, BorderLayout.NORTH);
        navigation.add(body, BorderLayout.CENTER);
        navigation.add(new JLabel("AI 建议：功能待完善"), BorderLayout.SOUTH);
        return navigation;
    }

    private void addPage(PageId pageId, String title, JPanel page, boolean primary) {
        pages.add(page, pageId.name());
        if (!primary) {
            return;
        }
        JToggleButton button = new JToggleButton(title);
        button.putClientProperty("pageId", pageId);
        button.addActionListener(event -> navigatePrimary(pageId));
        navigationGroup.add(button);
        navigationButtons.add(button);
    }

    private boolean navigatePrimary(PageId target) {
        requireEventDispatchThread();
        Objects.requireNonNull(target, "target");
        if (!target.isPrimaryNavigation()) {
            throw new IllegalArgumentException("主菜单不能打开二级页面：" + target);
        }
        if (navigation.currentPage() == target) {
            return true;
        }
        if (navigation.currentPage() == PageId.ENTRY_SETTINGS && target == PageId.ENTRY) {
            backToEntry();
            return true;
        }
        if (navigation.currentPage() == PageId.ENTRY
                || navigation.currentPage() == PageId.ENTRY_SETTINGS) {
            return prepareEntryLeaveTo(target);
        }
        openPrimary(target);
        return true;
    }

    private boolean prepareEntryLeaveTo(PageId target) {
        EntryNavigationController.LeaveDecision decision = navigationController.requestLeave();
        switch (decision) {
            case PROCEED -> {
                leaveEntryWithoutPrompt();
                openPrimary(target);
            }
            case SAVE -> {
                restoreNavigationSelection();
                entryView.saveDraft(saved -> {
                    if (saved) {
                        openPrimary(target);
                    }
                });
            }
            case DISCARD -> {
                restoreNavigationSelection();
                entryView.discardDraft(discarded -> {
                    if (discarded) {
                        openPrimary(target);
                    }
                });
            }
            case DISCARD_EDIT -> {
                leaveEntryWithoutPrompt();
                openPrimary(target);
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
        return decision == EntryNavigationController.LeaveDecision.PROCEED
                || decision == EntryNavigationController.LeaveDecision.DISCARD_EDIT;
    }

    private void openPrimary(PageId target) {
        ReturnContext<BillsView.BillsPageState> returnContext = editingReturnContext;
        editingReturnContext = null;
        navigation.openPrimary(target);
        if (target == PageId.BILLS) {
            billsView.refresh();
            if (returnContext != null) {
                billsView.restoreReturnContext(returnContext);
            }
        }
        showPage(target);
    }

    private void leaveEntryWithoutPrompt() {
        if (entryView.isEditing()) {
            entryView.abandonEditing();
        }
        editingReturnContext = null;
    }

    private void openMetadataSettings() {
        requireEventDispatchThread();
        navigation.openSecondary(PageId.ENTRY_SETTINGS, ReturnContext.page(PageId.ENTRY));
        metadataView.refresh();
        showPage(PageId.ENTRY_SETTINGS);
        status.setText("管理分类和标签；返回后记账表单会完整保留并重新确认失效选项。");
    }

    private void backToEntry() {
        if (metadataView.hasPendingWrite()) {
            status.setText("分类或标签修改仍在保存；完成前不能返回。");
            return;
        }
        ReturnContext<?> restored = navigation.goBack().orElse(null);
        if (restored == null) {
            return;
        }
        showPage(PageId.ENTRY);
        entryView.reconcileSelections();
        metadataView.refresh();
        referenceBanner.refresh();
        status.setText("已返回记一笔；完整表单已保留。");
    }

    private void startEditingBill(Bill bill) {
        requireEventDispatchThread();
        editingReturnContext = billsView.captureReturnContext();
        navigation.openPrimary(PageId.ENTRY);
        entryView.startEditing(bill, snapshot());
        showPage(PageId.ENTRY);
        status.setText("编辑账单；返回账单页时会恢复周期、筛选和列表位置。");
    }

    private void finishEditingBill(Bill bill) {
        ReturnContext<BillsView.BillsPageState> context = editingReturnContext;
        editingReturnContext = null;
        entryView.abandonEditing();
        openPrimary(PageId.BILLS);
        if (context != null) {
            billsView.restoreReturnContext(context);
        }
        billsView.showSavedButNotVisible(bill);
    }

    private void finishNewBill(Bill bill) {
        billsView.refresh();
        metadataView.refresh();
        referenceBanner.refresh();
    }

    private void showPage(PageId pageId) {
        pageLayout.show(pages, pageId.name());
        selectNavigation(pageId);
        updateStatus(pageId);
    }

    private void selectNavigation(PageId pageId) {
        for (var button : java.util.Collections.list(navigationGroup.getElements())) {
            button.setSelected(button.getClientProperty("pageId") == pageId);
        }
    }

    private void restoreNavigationSelection() {
        selectNavigation(navigation.currentPage());
    }

    private void updateStatus(PageId pageId) {
        AppSnapshot snapshot = snapshot();
        switch (pageId) {
            case ENTRY -> status.setText("记一笔；分类 " + snapshot.data().categories().size()
                    + " 个，标签 " + snapshot.data().tags().size()
                    + " 个。明确保存的草稿可在下次进入时恢复。");
            case ENTRY_SETTINGS -> status.setText(
                    "分类与标签管理；真实写入依赖 A 的 MetadataService。");
            case BILLS -> status.setText(
                    "账单页外壳；真实查询、排序和金额汇总等待 C 的 QueryService。");
            case IMPORT -> status.setText("导入页等待格式与导入服务契约。");
        }
    }

    protected int draftAction() {
        if (draftActionChooser != null) {
            return draftActionChooser.getAsInt();
        }
        Object[] options = {"保存", "不保存"};
        return JOptionPane.showOptionDialog(frame,
                "当前有未完成或已保存的记账草稿，是否保存草稿？", "是否保存草稿",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[0]);
    }

    private int editAction() {
        if (editActionChooser != null) {
            return editActionChooser.getAsInt();
        }
        Object[] options = {"放弃修改", "取消"};
        return JOptionPane.showOptionDialog(frame,
                "当前编辑尚未保存，是否放弃修改？", "放弃修改",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[1]);
    }

    private boolean requestClose() {
        requireEventDispatchThread();
        if (hasPendingWrite()) {
            if (closePending) {
                return false;
            }
            closePending = true;
            status.setText("正在处理写入或草稿；操作完成后将继续关闭流程。");
            return false;
        }
        if (entryView.hasUnresolvedDraftCleanup()) {
            status.setText("账单已保存，但草稿尚未清理；请先重试清理后再退出。");
            return false;
        }
        EntryNavigationController.LeaveDecision decision = navigationController.requestLeave();
        switch (decision) {
            case PROCEED, DISCARD_EDIT -> disposeWindow();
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
        return decision == EntryNavigationController.LeaveDecision.PROCEED
                || decision == EntryNavigationController.LeaveDecision.DISCARD_EDIT;
    }

    private boolean hasPendingWrite() {
        return entryView.isBusy()
                || metadataView.hasPendingWrite()
                || billsView.hasPendingWrite()
                || cleanupView != null && cleanupView.hasPendingWrite();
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
            disposeReferenceCleanupResources();
            entryView.dispose();
            metadataView.dispose();
            billsView.dispose();
            frame.dispose();
        }
    }

    private void openReferenceCleanup(DisabledReferenceReport report) {
        requireEventDispatchThread();
        disposeReferenceCleanupResources();
        ReferenceCleanupView view = new ReferenceCleanupView(
                this::snapshot, usageService, billService);
        view.setCompletedAction(this::refreshSnapshotViews);
        view.setOperationFinishedAction(this::resumePendingClose);
        cleanupView = view;
        JDialog dialog = new JDialog(frame, "失效引用清理", false);
        cleanupDialog = dialog;
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.setLayout(new BorderLayout());
        dialog.add(view, BorderLayout.CENTER);
        JButton close = new JButton("关闭");
        close.addActionListener(event -> {
            if (view.requestClose()) {
                disposeReferenceCleanupResources();
            }
        });
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(view.report().isEmpty() ? new JLabel("没有待清理项。")
                : new JLabel("受影响账单 " + report.affectedBillCount() + " 笔"),
                BorderLayout.WEST);
        footer.add(close, BorderLayout.EAST);
        dialog.add(footer, BorderLayout.SOUTH);
        dialog.setSize(920, 620);
        dialog.setLocationRelativeTo(frame);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (view.requestClose()) {
                    disposeReferenceCleanupResources();
                }
            }

            @Override
            public void windowClosed(WindowEvent event) {
                if (cleanupDialog == dialog) {
                    disposeReferenceCleanupResources();
                }
            }
        });
        dialog.setVisible(true);
    }

    private void disposeReferenceCleanupResources() {
        JDialog dialog = cleanupDialog;
        ReferenceCleanupView view = cleanupView;
        cleanupDialog = null;
        cleanupView = null;
        if (dialog != null) {
            dialog.dispose();
        }
        if (view != null) {
            view.dispose();
        }
    }

    private void applyDataChanged(DataChanged event) {
        requireEventDispatchThread();
        Objects.requireNonNull(event, "event");
        if (disposed || event.newRevision() <= currentSnapshot.revision()) {
            return;
        }
        currentSnapshot = event.snapshot();
        refreshSnapshotViews();
        status.setText("数据已刷新到 revision " + event.newRevision()
                + "；分类、标签和账单视图已同步。");
    }

    private void refreshSnapshotViews() {
        requireEventDispatchThread();
        entryView.reconcileSelections();
        metadataView.refresh();
        billsView.refresh();
        referenceBanner.refresh();
    }

    private AppSnapshot snapshot() {
        return currentSnapshot;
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
