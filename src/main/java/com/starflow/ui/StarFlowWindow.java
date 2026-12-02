package com.starflow.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.bill.BillService;
import com.starflow.application.commit.DataChanged;
import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.query.BillQuery;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.application.preferences.UiPreferences;
import com.starflow.domain.enums.ViewMode;
import com.starflow.application.statistics.SelectionState;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.ui.bills.BillsPageState;
import com.starflow.ui.bills.BillsView;
import com.starflow.ui.entry.EntryPresenter;
import com.starflow.ui.entry.EntryView;
import com.starflow.ui.importing.ImportView;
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
    private final java.util.Map<PageId, javax.swing.JButton> navigationButtons =
            new java.util.EnumMap<>(PageId.class);
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final AppShell shell;
    private final NavigationService navigation = new NavigationService();
    private final EntryView entryView;
    private final MetadataSettingsView metadataView;
    private final BillsView billsView;
    private final ImportView importView;
    private final DisabledReferenceBanner referenceBanner;
    private final IntSupplier draftActionChooser;
    private final IntSupplier editActionChooser;
    private final com.starflow.application.preferences.UiPreferencesStore preferencesStore;
    private UiPreferences preferences;
    private final EntryNavigationController navigationController;
    private final SwingDataChangedDispatcher dataChangedDispatcher;
    private final MetadataUsageService usageService;
    private final MetadataService metadataService;
    private final AppContext context;
    private final BillService billService;
    private final java.util.concurrent.ExecutorService dialogExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "starflow-dialog-background");
                thread.setDaemon(true);
                return thread;
            });
    private volatile AppSnapshot currentSnapshot;
    private ReturnContext<BillsPageState> editingReturnContext;
    private java.util.UUID editingRecentBillId;
    private JDialog metadataDialog;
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
        this.context = context;
        this.currentSnapshot = context.snapshot();
        this.usageService = usageService;
        this.metadataService = metadataService;
        this.billService = billService;
        this.draftActionChooser = draftActionChooser;
        this.editActionChooser = editActionChooser;
        this.preferencesStore = context.uiPreferencesStore();
        this.preferences = preferencesStore.load();
        this.dataChangedDispatcher = new SwingDataChangedDispatcher(this::applyDataChanged);

        frame = new JFrame("星记 StarFlow");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(1280, 800));
        frame.setUndecorated(false);

        entryView = new EntryView(context.clock(), this::snapshot, presenter, draftService);
        entryView.setMetadataService(metadataService);
        entryView.setManageMetadataAction(this::openMetadataSettings);
        entryView.setSnapshotRefreshAction(this::refreshSnapshotViews);
        entryView.setOperationFinishedAction(this::resumePendingClose);
        entryView.setEditSavedAction(this::finishEditingBill);
        entryView.setEntrySavedAction(this::finishNewBill);
        entryView.setOverviewViewAllAction(() -> navigatePrimary(PageId.BILLS));
        entryView.setOverviewViewDetailAction(this::viewRecentBillDetail);
        entryView.setOverviewEditAction(this::editRecentBill);
        navigationController = new EntryNavigationController(entryView,
                this::draftAction, this::editAction);

        metadataView = new MetadataSettingsView(this::snapshot, metadataService, usageService,
                this::backToEntry);
        billsView = new BillsView(this::snapshot, billService, this::startEditingBill,
                context.queryService(), context.statisticsService());
        billsView.setMetadataService(metadataService);
        billsView.setManageMetadataAction(this::openMetadataSettings);
        importView = new ImportView(this::snapshot, context.importService(),
                context.aiCategoryAdvisor(), preferencesStore);
        metadataView.setOperationFinishedAction(this::resumePendingClose);
        billsView.setOperationFinishedAction(this::resumePendingClose);
        importView.setOperationFinishedAction(this::resumePendingClose);
        importView.setViewBatchAction(this::openImportedBatch);
        importView.setReturnToBillsAction(() -> navigatePrimary(PageId.BILLS));
        referenceBanner = new DisabledReferenceBanner(usageService);
        referenceBanner.setOpenCleanupAction(this::openReferenceCleanup);

        addPage(PageId.ENTRY, "记一笔", entryView, true);
        addPage(PageId.BILLS, "账单详细", billsView, true);
        addPage(PageId.IMPORT, "导入账单", importView, true);
        addPage(PageId.ENTRY_SETTINGS, "分类与标签", metadataView, false);
        shell = new AppShell(frame, pages);
        shell.setNavigationHandler(this::navigatePrimary);
        shell.setCollapsed(preferences.sidebarCollapsed());
        shell.setCollapseHandler(this::rememberSidebarCollapsed);
        JPanel content = new JPanel(new BorderLayout());
        content.add(shell, BorderLayout.CENTER);
        JPanel top = new JPanel(new BorderLayout());
        top.add(referenceBanner, BorderLayout.NORTH);
        top.add(content, BorderLayout.CENTER);
        frame.setContentPane(top);
        shell.setStatusToolTip("当前数据目录：" + paths.dataDirectory());
        status.setVisible(false);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestClose();
            }
        });
        frame.setSize(1440, 900);
        frame.setLocationRelativeTo(null);
        restoreBillsPreferences();
        showPage(PageId.ENTRY);
        entryView.loadPersistedDraft();
        refreshEntryOverview();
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

    ImportView importViewForTest() {
        return importView;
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

    private void addPage(PageId pageId, String title, JPanel page, boolean primary) {
        pages.add(page, pageId.name());
        if (!primary) {
            return;
        }
        // 导航按钮由 AppShell 根据 PageId 统一创建。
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
        if (navigation.currentPage() == PageId.BILLS && target != PageId.BILLS) {
            rememberBillsPreferences();
        }
        ReturnContext<BillsPageState> returnContext = editingReturnContext;
        editingReturnContext = null;
        editingRecentBillId = null;
        navigation.openPrimary(target);
        if (target == PageId.BILLS) {
            billsView.refresh();
            if (returnContext != null) {
                billsView.restoreReturnContext(returnContext);
            }
        }
        if (target == PageId.IMPORT) {
            importView.prepareForDisplay();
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
        metadataView.refresh();
        if (metadataDialog != null && metadataDialog.isShowing()) {
            metadataDialog.toFront();
            return;
        }
        JDialog dialog = new JDialog(frame, "分类与标签管理", JDialog.ModalityType.APPLICATION_MODAL);
        metadataDialog = dialog;
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.setContentPane(metadataView);
        dialog.setSize(920, 640);
        dialog.setMinimumSize(new Dimension(780, 520));
        dialog.setLocationRelativeTo(frame);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                closeMetadataDialog();
            }
        });
        status.setText("管理分类和标签；关闭弹层后当前表单会完整保留并同步失效选项。");
        dialog.setVisible(true);
    }

    private void closeMetadataDialog() {
        if (metadataView.hasPendingWrite()) {
            status.setText("分类或标签修改仍在保存；完成前不能关闭。");
            return;
        }
        JDialog dialog = metadataDialog;
        metadataDialog = null;
        if (dialog != null) {
            dialog.dispose();
        }
        pages.add(metadataView, PageId.ENTRY_SETTINGS.name());
        entryView.reconcileSelections();
        billsView.refresh();
        metadataView.refresh();
        referenceBanner.refresh();
        updateStatus(navigation.currentPage());
        status.setText("已关闭分类与标签管理；当前表单已完整保留。");
    }

    private void backToEntry() {
        if (metadataDialog != null) {
            closeMetadataDialog();
            return;
        }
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

    private void viewRecentBillDetail(java.util.UUID billId) {
        Bill bill = currentSnapshot.data().bills().stream()
                .filter(value -> value.id().equals(billId)).findFirst().orElse(null);
        if (navigatePrimary(PageId.BILLS) && bill != null) {
            billsView.locateBill(bill.id());
        }
    }

    private void editRecentBill(java.util.UUID billId) {
        requireEventDispatchThread();
        Bill bill = currentSnapshot.data().bills().stream()
                .filter(value -> value.id().equals(billId)).findFirst().orElse(null);
        if (bill == null) {
            return;
        }
        com.starflow.ui.component.EditBillDialog dialog = new com.starflow.ui.component.EditBillDialog(
                frame, bill, context.clock(), this::snapshot, billService,
                metadataService, dialogExecutor, this::openMetadataSettings, saved -> {
                    refreshSnapshotViews();
                    if (saved != null) {
                        entryView.expandRecentBill(saved.id());
                    }
                    status.setText("已保存最近账单并刷新右栏。");
                });
        dialog.showDialog();
    }

    private void startEditingBill(Bill bill) {
        requireEventDispatchThread();
        editingRecentBillId = null;
        editingReturnContext = billsView.captureReturnContext();
        navigation.openPrimary(PageId.ENTRY);
        entryView.startEditing(bill, snapshot());
        showPage(PageId.ENTRY);
        status.setText("编辑账单；返回账单页时会恢复周期、筛选和列表位置。");
    }

    private void finishEditingBill(Bill bill) {
        java.util.UUID recentId = editingRecentBillId;
        ReturnContext<BillsPageState> context = editingReturnContext;
        editingRecentBillId = null;
        editingReturnContext = null;
        entryView.abandonEditing();
        if (recentId != null) {
            showPage(PageId.ENTRY);
            refreshEntryOverview();
            entryView.expandRecentBill(bill != null ? bill.id() : recentId);
            status.setText("已保存最近账单并恢复右栏展开状态。");
            return;
        }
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
        if (navigation.currentPage() == PageId.BILLS && pageId != PageId.BILLS) {
            rememberBillsPreferences();
        }
        pageLayout.show(pages, pageId.name());
        selectNavigation(pageId);
        updateStatus(pageId);
    }

    private void selectNavigation(PageId pageId) {
        shell.setSelected(pageId);
    }

    private void restoreNavigationSelection() {
        selectNavigation(navigation.currentPage());
    }

    private void updateStatus(PageId pageId) {
        AppSnapshot snapshot = snapshot();
        String text = switch (pageId) {
            case ENTRY -> "记一笔 · 分类 " + snapshot.data().categories().size()
                    + " 个 · 标签 " + snapshot.data().tags().size() + " 个";
            case ENTRY_SETTINGS -> "分类与标签管理 · 关闭弹层后表单保持";
            case BILLS -> "账单详细 · revision " + snapshot.revision();
            case IMPORT -> "导入账单 · CSV 四阶段流程";
        };
        shell.setStatus(text);
    }

    private void rememberSidebarCollapsed(boolean collapsed) {
        preferences = new UiPreferences(collapsed, preferences.importAiEnabled(),
                preferences.lastViewMode(), preferences.lastSelectedDate(),
                preferences.lastCalendarMetric(), preferences.lastCategoryIds(),
                preferences.lastTagIds());
        savePreferences("侧栏设置已保存。");
    }

    private void savePreferences(String successStatus) {
        com.starflow.application.result.Result<Void> result = preferencesStore.save(preferences);
        if (result instanceof com.starflow.application.result.Result.Failure<?> failure) {
            status.setText("界面偏好保存失败：" + failure.message());
        } else if (successStatus != null) {
            status.setText(successStatus);
        }
    }

    private void rememberBillsPreferences() {
        if (billsView == null) {
            return;
        }
        BillsPageState state = billsView.captureState();
        preferences = withBillsState(preferences, state);
        savePreferences(null);
    }

    private void restoreBillsPreferences() {
        if (preferences.lastViewMode() == null || preferences.lastSelectedDate() == null) {
            return;
        }
        billsView.restoreState(restoreBillsState(preferences, billsView.captureState()));
    }

    static UiPreferences withBillsState(UiPreferences preferences, BillsPageState state) {
        return new UiPreferences(preferences.sidebarCollapsed(), preferences.importAiEnabled(),
                state.granularityOverride(), state.anchorDate(),
                state.query().derivedCalendarMetric(), List.copyOf(state.query().categoryIds()),
                List.copyOf(state.query().tagIds()));
    }

    static BillsPageState restoreBillsState(UiPreferences preferences, BillsPageState defaults) {
        java.util.Set<com.starflow.domain.enums.BillType> types =
                switch (preferences.lastCalendarMetric()) {
                    case INCOME -> java.util.Set.of(com.starflow.domain.enums.BillType.INCOME);
                    case EXPENSE -> java.util.Set.of(com.starflow.domain.enums.BillType.EXPENSE);
                    case TOTAL -> java.util.Set.of();
                };
        BillQuery query = new BillQuery(types,
                new java.util.LinkedHashSet<>(preferences.lastCategoryIds()),
                new java.util.LinkedHashSet<>(preferences.lastTagIds()),
                defaults.query().keyword(), defaults.query().importBatchId());
        return new BillsPageState(defaults.outerRange(), preferences.lastViewMode(),
                preferences.lastSelectedDate(), query, defaults.sortKey(), defaults.selection(),
                defaults.scrollPosition(), defaults.selectedBillId());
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
                || importView.hasPendingWrite()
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
        rememberBillsPreferences();
        dataChangedDispatcher.dispose();
        try {
            windowDisposedAction.run();
        } finally {
            if (metadataDialog != null) {
                metadataDialog.dispose();
                metadataDialog = null;
            }
            disposeReferenceCleanupResources();
            dialogExecutor.shutdownNow();
            entryView.dispose();
            metadataView.dispose();
            billsView.dispose();
            importView.dispose();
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
        refreshEntryOverview();
        entryView.reconcileSelections();
        metadataView.refresh();
        billsView.refresh();
        importView.snapshotChanged();
        referenceBanner.refresh();
    }

    private AppSnapshot snapshot() {
        return currentSnapshot;
    }

    private void refreshEntryOverview() {
        try {
            entryView.renderOverview(context.statisticsService().calculateEntryOverview(
                    currentSnapshot, java.time.LocalDate.now(context.clock()), 4));
        } catch (RuntimeException exception) {
            shell.setStatus("右栏概览刷新失败：" + exception.getMessage());
        }
    }

    private void openImportedBatch(java.util.UUID batchId, LocalDate latestOccurredDate) {
        requireEventDispatchThread();
        if (batchId == null || latestOccurredDate == null) {
            status.setText("导入批次定位信息缺失，无法打开账单详细。");
            return;
        }
        BillsPageState current = billsView.captureState();
        BillQuery query = new BillQuery(java.util.Set.of(), java.util.Set.of(), java.util.Set.of(),
                "", batchId);
        LocalDate anchor = latestOccurredDate;
        BillsPageState imported = new BillsPageState(null, ViewMode.MONTH, anchor, query,
                current.sortKey(), SelectionState.none(), 0, null);
        navigation.openPrimary(PageId.BILLS);
        billsView.refresh();
        billsView.restoreImportedBatch(imported);
        showPage(PageId.BILLS);
        status.setText("已打开导入批次 " + batchId + "，定位到 " + anchor + "。");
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
