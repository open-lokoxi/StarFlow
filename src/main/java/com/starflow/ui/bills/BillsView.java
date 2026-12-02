package com.starflow.ui.bills;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.query.BillView;
import com.starflow.application.query.DateGroupView;
import com.starflow.application.query.QueryService;
import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsContext;
import com.starflow.application.statistics.StatisticsService;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.PeriodWindow;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.validation.Money;
import com.starflow.ui.UiState;
import com.starflow.ui.component.statistics.AnnualHeatmapListener;
import com.starflow.ui.component.statistics.AnnualHeatmapPanel;
import com.starflow.ui.component.statistics.OverviewBarChartListener;
import com.starflow.ui.component.statistics.OverviewBarChartPanel;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.navigation.ReturnContext;

/**
 * BILLS 页面外壳。周期、筛选和表格事件先就位；真实查询、排序、分桶与金额
 * 汇总仍等待 C 的 QueryService/StatisticsView，本页不从原始账单另算一套金额。
 */
public final class BillsView extends JPanel {
    private final Supplier<AppSnapshot> snapshotSource;
    private final BillService billService;
    private final QueryService queryService;
    private final StatisticsService statisticsService;
    private final ExecutorService executor;
    private final Consumer<Bill> editAction;
    private final DefaultListModel<Tag> tagFilterModel = new DefaultListModel<>();
    private final JList<Tag> tagFilterList = new JList<>(tagFilterModel);
    private final DefaultListModel<CategoryFilter> categoryFilterModel = new DefaultListModel<>();
    private final JList<CategoryFilter> categoryFilterList = new JList<>(categoryFilterModel);
    private final JComboBox<ViewMode> periodMode = new JComboBox<>(ViewMode.values());
    private final JTextField anchorDate = new JTextField(10);
    private final JComboBox<TypeFilter> typeFilter = new JComboBox<>(TypeFilter.values());
    private final JComboBox<SortOption> sortOption = new JComboBox<>(SortOption.values());
    private final JTextField keywordFilter = new JTextField(14);
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"时间", "类型", "金额", "分类", "标签", "用途", "支付方式", "备注"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable billTable = new JTable(tableModel);
    private final JLabel periodSummary = new JLabel("当前周期汇总：尚未加载。");
    private final JLabel selectionTotal = new JLabel("当前选中范围合计：尚未加载。");
    private final JLabel emptyState = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel("账单页准备就绪。");
    private final JButton editButton = new JButton("编辑");
    private final JButton deleteButton = new JButton("删除");
    private final JButton refreshButton = new JButton("刷新");
    private final JButton clearFiltersButton = new JButton("清除筛选");
    private final JLabel outerRangeLabel = new JLabel("时间范围：全范围");
    private final JLabel autoGranularityLabel = new JLabel("自动粒度");
    private final JLabel chartSubtitle = new JLabel("当前周期");
    private final JButton openRangeButton = new JButton("选择时间范围");
    private final JButton clearRangeButton = new JButton("清空时间范围");
    private final JButton previousPeriodButton = new JButton("‹");
    private final JButton nextPeriodButton = new JButton("›");
    private final JButton autoGranularityButton = new JButton("自动");
    private final JButton totalTypeButton = new JButton("总");
    private final JButton incomeTypeButton = new JButton("收");
    private final JButton expenseTypeButton = new JButton("支");
    private final JComboBox<ViewMode> chartMode = new JComboBox<>(ViewMode.values());
    private UiState state = UiState.EMPTY;
    private boolean busy;
    private int updatingFilterControls;
    private Runnable operationFinished = () -> { };
    private List<Bill> visibleBills = List.of();
    private List<BillView> visibleBillViews = List.of();
    private final OverviewBarChartPanel overviewChart;
    private final AnnualHeatmapPanel heatmap;
    private final JPanel pageContent = new JPanel(new BorderLayout(0, 12));
    private final JScrollPane pageScroll = new JScrollPane(pageContent);
    private StatisticsView statisticsView;
    private DateRange outerRange;
    private SelectionState selection = SelectionState.none();
    private final JPanel dateRail = new JPanel();
    private final JLabel flatModeNotice = new JLabel(" ");
    private java.util.Set<LocalDate> groupStartDates = java.util.Set.of();
    private ReturnContext<BillsPageState> pendingReturnContext;

    public BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
                     Consumer<Bill> editAction) {
        this(snapshotSource, billService, editAction, null, null);
    }

    public BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
                     Consumer<Bill> editAction, QueryService queryService,
                     StatisticsService statisticsService) {
        this(snapshotSource, billService, editAction, queryService, statisticsService,
                Executors.newSingleThreadExecutor(task -> {
                    Thread thread = new Thread(task, "starflow-bills-background");
                    thread.setDaemon(true);
                    return thread;
                }));
    }

    BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
              Consumer<Bill> editAction, QueryService queryService,
              StatisticsService statisticsService, ExecutorService executor) {
        super(new BorderLayout(0, 10));
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.billService = billService;
        this.queryService = queryService;
        this.statisticsService = statisticsService;
        this.editAction = Objects.requireNonNull(editAction, "editAction");
        this.executor = Objects.requireNonNull(executor, "executor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        tagFilterList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tagFilterList.setVisibleRowCount(4);
        tagFilterList.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list,
                        value instanceof Tag tag ? tag.name() : value, index, selected, focused);
            }
        });
        categoryFilterList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        categoryFilterList.setVisibleRowCount(4);
        billTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        overviewChart = new OverviewBarChartPanel(new OverviewBarChartListener() {
            @Override public void onBarClicked(com.starflow.domain.statistics.PeriodBucket bucket, BillType barType) {
                selectBar(bucket, barType);
            }
            @Override public void onGranularitySelected(ViewMode mode) {
                setGranularity(mode);
            }
            @Override public void onAutoGranularityRequested() {
                setGranularity(null);
            }
            @Override public void onStepPeriod(int delta) {
                stepPeriod(delta);
            }
            @Override public void onClearSelectionRequested() {
                clearSelection();
            }
        });
        heatmap = new AnnualHeatmapPanel(new AnnualHeatmapListener() {
            @Override public void onDayClicked(LocalDate date) {
                selectDay(date);
            }
            @Override public void onMetricSelected(CalendarMetric metric) {
                setMetric(metric);
            }
        });
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getVerticalScrollBar().setUnitIncrement(18);
        pageScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pageContent.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        pageContent.add(header(), BorderLayout.NORTH);
        pageContent.add(body(), BorderLayout.CENTER);
        add(pageScroll, BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
        initializePeriodState();
        wireActions();
        refresh();
    }

    public UiState state() {
        requireEventDispatchThread();
        return state;
    }

    public boolean hasPendingWrite() {
        requireEventDispatchThread();
        return busy;
    }

    public void setOperationFinishedAction(Runnable action) {
        operationFinished = Objects.requireNonNull(action, "action");
    }

    public ReturnContext<BillsPageState> captureReturnContext() {
        requireEventDispatchThread();
        pendingReturnContext = new ReturnContext<>(PageId.BILLS, captureState());
        return pendingReturnContext;
    }

    public void restoreReturnContext(ReturnContext<?> context) {
        requireEventDispatchThread();
        if (context == null || context.pageId() != PageId.BILLS
                || !(context.state() instanceof BillsPageState pageState)) {
            return;
        }
        restoreState(pageState);
    }

    public BillsPageState captureState() {
        requireEventDispatchThread();
        BillView selected = selectedBillView();
        return new BillsPageState(outerRange, (ViewMode) periodMode.getSelectedItem(),
                parseAnchorDateOrToday(), currentQuery(), currentSortKey(), selection,
                pageScroll.getVerticalScrollBar().getValue(),
                selected == null ? null : selected.id());
    }

    public void restoreState(BillsPageState pageState) {
        requireEventDispatchThread();
        if (pageState == null) {
            return;
        }
        restoreWorkingState(pageState);
        refresh();
    }

    public void refresh() {
        requireEventDispatchThread();
        AppSnapshot snapshot = snapshotSource.get();
        tableModel.setRowCount(0);
        visibleBills = List.of();
        visibleBillViews = List.of();
        statisticsView = null;
        updatingFilterControls++;
        try {
            refreshFilterOptions();
        } finally {
            updatingFilterControls--;
        }

        if (snapshot == null) {
            state = UiState.EMPTY;
            clearSummaries();
            emptyState.setText("当前没有可读取的账本；请检查数据目录后重试。");
            updateAvailability();
            return;
        }

        BillQuery query = currentQuery();
        BillSortKey sortKey = currentSortKey();
        try {
            if (statisticsService != null) {
                statisticsView = statisticsService.calculate(snapshot,
                        new StatisticsContext(outerRange, (ViewMode) periodMode.getSelectedItem(),
                                parseAnchorDateOrToday(), query, selection, sortKey),
                        rangeLimitDate(snapshot));
                visibleBillViews = statisticsView.list();
                renderStatisticsSummary(statisticsView);
            } else if (queryService != null) {
                visibleBillViews = queryService.query(snapshot, query, null, sortKey);
                renderVisibleBillViews();
                renderQuerySummary(visibleBillViews);
            } else {
                visibleBills = snapshot.data().bills();
                renderLegacyBills(snapshot);
                clearSummaries();
            }
        } catch (RuntimeException exception) {
            state = UiState.ERROR;
            clearSummaries();
            emptyState.setText("账单查询失败；请刷新后重试。");
            status.setText("账单查询失败：" + exception.getMessage());
            updateAvailability();
            return;
        }

        if (statisticsService != null && statisticsView != null) {
            renderStatisticsRows(statisticsView);
            renderCharts(statisticsView);
            syncGranularityControls(statisticsView);
            renderDateRail(statisticsView);
        } else if (!visibleBillViews.isEmpty()) {
            renderBillViewRows();
            clearCharts();
        } else if (!visibleBills.isEmpty()) {
            renderLegacyBills(snapshot);
            clearCharts();
        }

        if (visibleBills.isEmpty() && visibleBillViews.isEmpty()) {
            state = UiState.EMPTY;
            emptyState.setText(hasActiveFilters()
                    ? "没有符合当前筛选的账单；可清除筛选。"
                    : "当前周期还没有账单；可去记一笔。");
        } else {
            state = UiState.READY;
            emptyState.setText("");
        }
        updateAvailability();
    }

    private LocalDate rangeLimitDate(AppSnapshot snapshot) {
        LocalDate latest = snapshot.data().bills().stream()
                .map(bill -> bill.occurredAt().toLocalDate()).max(LocalDate::compareTo).orElse(null);
        LocalDate today = LocalDate.now();
        return latest != null && latest.isAfter(today) ? latest : today;
    }

    private void renderStatisticsRows(StatisticsView view) {
        visibleBills = mapVisibleBills(Objects.requireNonNull(snapshotSource.get()), view.list());
        visibleBillViews = view.list();
        renderBillViewRows();
    }

    private void renderStatisticsSummary(StatisticsView view) {
        outerRangeLabel.setText("时间范围：" + rangeLabel(view.effectiveOuterRange()));
        clearRangeButton.setEnabled(view.customOuterRange());
        periodSummary.setText("范围 " + rangeLabel(view.effectiveOuterRange())
                + " ｜ 收入 " + Money.formatCent(view.outerSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.outerSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.outerSummary().balanceCent()));
        selectionTotal.setText("当前选中范围 " + rangeLabel(view.activeListRange())
                + " ｜ 收入 " + Money.formatCent(view.subRangeSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.subRangeSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.subRangeSummary().balanceCent()));
    }

    private void renderQuerySummary(List<BillView> bills) {
        long income = 0;
        long expense = 0;
        for (BillView bill : bills) {
            if (bill.type() == BillType.INCOME) {
                income = Math.addExact(income, bill.amountCent());
            } else {
                expense = Math.addExact(expense, bill.amountCent());
            }
        }
        periodSummary.setText("查询结果合计：收入 " + Money.formatCent(income)
                + "  支出 " + Money.formatCent(expense)
                + "  结余 " + Money.formatCent(Math.subtractExact(income, expense)));
        selectionTotal.setText("当前列表共 " + bills.size() + " 笔账单。");
    }

    private void clearSummaries() {
        periodSummary.setText("当前周期汇总：尚未加载。");
        selectionTotal.setText("当前选中范围合计：尚未加载。");
    }

    private List<Bill> mapVisibleBills(AppSnapshot snapshot, List<BillView> views) {
        Set<UUID> ids = new LinkedHashSet<>(views.stream().map(BillView::id).toList());
        return snapshot.data().bills().stream().filter(bill -> ids.contains(bill.id())).toList();
    }

    private void renderBillViewRows() {
        visibleBills = mapVisibleBills(Objects.requireNonNull(snapshotSource.get()), visibleBillViews);
        for (BillView bill : visibleBillViews) {
            tableModel.addRow(new Object[]{
                    occurredAtLabel(bill.occurredAt(), bill.timePrecision()),
                    bill.type(), Money.formatCent(bill.amountCent()),
                    bill.categoryName(), String.join("、", bill.tagNames()),
                    bill.merchantOrPurpose(), paymentLabel(bill.paymentMethod()), bill.note()
            });
        }
    }

    private void renderLegacyBills(AppSnapshot snapshot) {
        for (Bill bill : visibleBills) {
            Category category = snapshot.categoriesById().get(bill.categoryId());
            List<String> tagNames = bill.tagIds().stream()
                    .map(snapshot.tagsById()::get)
                    .filter(Objects::nonNull)
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                    .map(Tag::name)
                    .toList();
            tableModel.addRow(new Object[]{
                    occurredAtLabel(bill.occurredAt(), bill.timePrecision()),
                    bill.type(), Money.formatCent(bill.amountCent()),
                    category == null ? "" : category.name(), String.join("、", tagNames),
                    bill.merchantOrPurpose(), paymentLabel(bill.paymentMethod()), bill.note()
            });
        }
    }

    private void renderVisibleBillViews() {
        renderBillViewRows();
    }

    private BillQuery currentQuery() {
        TypeFilter type = (TypeFilter) typeFilter.getSelectedItem();
        return new BillQuery(
                type == null || type.type() == null ? Set.of() : Set.of(type.type()),
                categoryFilterList.getSelectedValuesList().stream().map(CategoryFilter::categoryId)
                        .filter(Objects::nonNull)
                        .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)),
                tagFilterList.getSelectedValuesList().stream().map(Tag::id)
                        .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)),
                keywordFilter.getText(),
                null);
    }

    private BillSortKey currentSortKey() {
        SortOption option = (SortOption) sortOption.getSelectedItem();
        return option == null ? BillSortKey.OCCURRED_DESC : option.sortKey();
    }

    private static ViewMode viewModeOf(ChartGranularity granularity) {
        return switch (granularity) {
            case YEAR -> ViewMode.YEAR;
            case MONTH -> ViewMode.MONTH;
            case WEEK, DAY -> ViewMode.WEEK;
        };
    }

    private void renderCharts(StatisticsView view) {
        overviewChart.render(view, selection);
        heatmap.render(view, selection, rangeLimitDate(Objects.requireNonNull(snapshotSource.get())));
        chartSubtitle.setText(view.periodWindow().title());
    }

    private void clearCharts() {
        overviewChart.render(null, SelectionState.none());
        heatmap.render(null, SelectionState.none());
        chartSubtitle.setText("当前周期");
        outerRangeLabel.setText("时间范围：全范围");
        autoGranularityLabel.setText("自动粒度");
        dateRail.removeAll();
        dateRail.revalidate();
        dateRail.repaint();
    }

    private void syncGranularityControls(StatisticsView view) {
        updatingFilterControls++;
        try {
            ViewMode mode;
            if (view.singleDayForced()) {
                mode = ViewMode.WEEK;
            } else if (periodMode.getSelectedItem() instanceof ViewMode selected) {
                mode = selected;
            } else {
                mode = viewModeOf(view.effectiveGranularity());
            }
            chartMode.setSelectedItem(mode);
            chartMode.setEnabled(!view.singleDayForced());
            autoGranularityButton.setEnabled(!view.singleDayForced());
            autoGranularityLabel.setText(view.autoGranularityActive()
                    ? "自动（" + granularityLabel(view.effectiveGranularity()) + "）"
                    : "手动（" + granularityLabel(view.effectiveGranularity()) + "）");
            previousPeriodButton.setEnabled(view.periodWindow().canStepPrev());
            nextPeriodButton.setEnabled(view.periodWindow().canStepNext());
            highlightTypeButtons(view.derivedMetric());
        } finally {
            updatingFilterControls--;
        }
    }

    private static String granularityLabel(ChartGranularity granularity) {
        return switch (granularity) {
            case YEAR -> "年";
            case MONTH -> "月";
            case WEEK -> "周";
            case DAY -> "日";
        };
    }

    private void highlightTypeButtons(CalendarMetric metric) {
        styleTypeButton(totalTypeButton, metric == CalendarMetric.TOTAL);
        styleTypeButton(incomeTypeButton, metric == CalendarMetric.INCOME);
        styleTypeButton(expenseTypeButton, metric == CalendarMetric.EXPENSE);
    }

    private static void styleTypeButton(JButton button, boolean active) {
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setBackground(active ? new java.awt.Color(0x0071E3) : new java.awt.Color(0xF2F2F7));
        button.setForeground(active ? java.awt.Color.WHITE : new java.awt.Color(0x1D1D1F));
    }

    private void renderDateRail(StatisticsView view) {
        dateRail.removeAll();
        groupStartDates = java.util.Set.of();
        flatModeNotice.setText(view.flatMode() ? "按金额排序时不按日期分组" : " ");
        if (view.flatMode()) {
            dateRail.revalidate();
            dateRail.repaint();
            return;
        }
        java.util.Set<LocalDate> starts = new java.util.LinkedHashSet<>();
        LocalDate previous = null;
        for (int row = 0; row < visibleBillViews.size(); row++) {
            LocalDate date = visibleBillViews.get(row).occurredAt().toLocalDate();
            if (!date.equals(previous)) {
                starts.add(date);
                JLabel label = new JLabel(String.valueOf(date.getDayOfMonth()));
                label.setForeground(new java.awt.Color(0x86868B));
                label.setToolTipText(date + " 点击定位");
                label.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                label.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                        scrollToDate(date);
                    }
                    @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                        label.setForeground(new java.awt.Color(0x0071E3));
                    }
                    @Override public void mouseExited(java.awt.event.MouseEvent e) {
                        label.setForeground(new java.awt.Color(0x86868B));
                    }
                });
                dateRail.add(label);
            }
            previous = date;
        }
        groupStartDates = java.util.Set.copyOf(starts);
        dateRail.revalidate();
        dateRail.repaint();
    }

    private void scrollToDate(LocalDate date) {
        for (int row = 0; row < visibleBillViews.size(); row++) {
            if (visibleBillViews.get(row).occurredAt().toLocalDate().equals(date)) {
                billTable.setRowSelectionInterval(row, row);
                billTable.scrollRectToVisible(billTable.getCellRect(row, 0, true));
                status.setText("已定位到 " + date + "。");
                return;
            }
        }
    }
    private static String rangeLabel(DateRange range) {
        return range == null ? "全范围"
                : range.startInclusive() + " → " + range.endExclusive().minusDays(1);
    }

    private void restoreWorkingState(BillsPageState pageState) {
        DateRange outer = pageState.outerRange();
        this.outerRange = outer;
        this.selection = pageState.selection();
        if (outer != null) {
            anchorDate.setText(outer.startInclusive().toString());
        } else {
            anchorDate.setText(pageState.anchorDate().toString());
        }
        periodMode.setSelectedItem(pageState.granularityOverride());
        typeFilter.setSelectedItem(TypeFilter.from(pageState.query()));
        refreshFilterOptions();
        Set<UUID> categoryIds = pageState.query().categoryIds();
        categoryFilterList.clearSelection();
        for (int index = 0; index < categoryFilterModel.size(); index++) {
            if (categoryIds.contains(categoryFilterModel.get(index).categoryId())) {
                categoryFilterList.addSelectionInterval(index, index);
            }
        }
        tagFilterList.clearSelection();
        Set<UUID> tagIds = new LinkedHashSet<>(pageState.query().tagIds());
        for (int index = 0; index < tagFilterModel.size(); index++) {
            if (tagIds.contains(tagFilterModel.get(index).id())) {
                tagFilterList.addSelectionInterval(index, index);
            }
        }
        keywordFilter.setText(pageState.query().keyword());
        sortOption.setSelectedItem(SortOption.from(pageState.sortKey()));
        if (pageState.selectedBillId() != null) {
            for (int index = 0; index < billTable.getRowCount(); index++) {
                UUID rowId = index < visibleBillViews.size()
                        ? visibleBillViews.get(index).id()
                        : index < visibleBills.size() ? visibleBills.get(index).id() : null;
                if (pageState.selectedBillId().equals(rowId)) {
                    billTable.setRowSelectionInterval(index, index);
                    billTable.scrollRectToVisible(billTable.getCellRect(index, 0, true));
                    break;
                }
            }
        }
    }

    private Bill selectedVisibleBill() {
        int row = billTable.getSelectedRow();
        return row < 0 || row >= visibleBills.size() ? null : visibleBills.get(row);
    }

    /** Called after saving an edit; explains invisibility without pretending to query. */
    public void showSavedButNotVisible(Bill bill) {
        requireEventDispatchThread();
        if (bill == null) {
            return;
        }
        status.setText(matchesCurrentFilter(bill)
                ? "账单已保存，并且仍符合当前筛选。"
                : "账单已保存但当前不可见：它已不符合原周期或筛选条件。");
    }

    public void dispose() {
        executor.shutdownNow();
    }

    int rowCountForTest() {
        return billTable.getRowCount();
    }

    void selectRowForTest(int row) {
        billTable.setRowSelectionInterval(row, row);
    }

    String statusTextForTest() {
        return status.getText();
    }

    String periodSummaryForTest() {
        return periodSummary.getText();
    }

    String selectionTotalForTest() {
        return selectionTotal.getText();
    }

    String emptyTextForTest() {
        return emptyState.getText();
    }

    private JPanel header() {
        JPanel outer = new JPanel(new BorderLayout(0, 10));
        outer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(0xE5E5EA)),
                BorderFactory.createEmptyBorder(14, 18, 14, 18)));
        outer.setBackground(java.awt.Color.WHITE);
        JPanel titleRow = new JPanel(new BorderLayout());
        JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleLeft.setOpaque(false);
        JLabel title = new JLabel("账单详细");
        title.setFont(title.getFont().deriveFont(title.getFont().getSize2D() + 8));
        titleLeft.add(title);
        titleLeft.add(new JLabel("时间范围"));
        titleLeft.add(openRangeButton);
        titleLeft.add(clearRangeButton);
        titleLeft.add(outerRangeLabel);
        titleRow.add(titleLeft, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(refreshButton);
        actions.add(editButton);
        actions.add(deleteButton);
        titleRow.add(actions, BorderLayout.EAST);
        outer.add(titleRow, BorderLayout.NORTH);

        JPanel summaries = new JPanel(new GridLayout(3, 1, 0, 2));
        summaries.setOpaque(false);
        summaries.add(periodSummary);
        summaries.add(selectionTotal);
        JPanel typeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        typeRow.setOpaque(false);
        typeRow.add(new JLabel("图表类型"));
        typeRow.add(totalTypeButton);
        typeRow.add(incomeTypeButton);
        typeRow.add(expenseTypeButton);
        summaries.add(typeRow);
        outer.add(summaries, BorderLayout.CENTER);
        return outer;
    }

    private JPanel body() {
        JPanel filters = new JPanel(new GridLayout(0, 2, 6, 4));
        filters.setBorder(BorderFactory.createTitledBorder("公共筛选"));
        filters.add(new JLabel("粒度"));
        filters.add(chartMode);
        filters.add(new JLabel("锚点日期"));
        filters.add(anchorDate);
        filters.add(new JLabel("类型"));
        filters.add(typeFilter);
        filters.add(new JLabel("分类"));
        filters.add(new JScrollPane(categoryFilterList));
        filters.add(new JLabel("关键词"));
        filters.add(keywordFilter);
        filters.add(new JLabel("多标签"));
        filters.add(new JScrollPane(tagFilterList));
        filters.add(new JLabel("排序"));
        filters.add(sortOption);
        filters.add(clearFiltersButton);
        filters.add(new JLabel());

        dateRail.setLayout(new BoxLayout(dateRail, BoxLayout.Y_AXIS));
        dateRail.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 2));
        dateRail.setPreferredSize(new Dimension(40, 0));
        flatModeNotice.setForeground(new java.awt.Color(0x86868B));
        JPanel listPanel = new JPanel(new BorderLayout());
        listPanel.add(flatModeNotice, BorderLayout.NORTH);
        listPanel.add(new JScrollPane(billTable), BorderLayout.CENTER);
        listPanel.add(dateRail, BorderLayout.EAST);
        listPanel.add(emptyState, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, filters, listPanel);
        split.setResizeWeight(0.25);
        split.setBorder(BorderFactory.createEmptyBorder());

        JPanel charts = new JPanel(new GridLayout(1, 2, 12, 0));
        charts.add(chartCard("总览柱状图", overviewChart, true));
        charts.add(chartCard("每日消费热力点阵", heatmap, false));

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(charts);
        body.add(javax.swing.Box.createVerticalStrut(12));
        body.add(split);
        charts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 360));
        split.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return body;
    }

    private JPanel chartCard(String title, JPanel chart, boolean bar) {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(0xE5E5EA)),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        card.setBackground(java.awt.Color.WHITE);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        JLabel heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD));
        text.add(heading);
        text.add(chartSubtitle);
        head.add(text, BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        controls.setOpaque(false);
        if (bar) {
            controls.add(autoGranularityLabel);
            controls.add(autoGranularityButton);
            controls.add(previousPeriodButton);
            controls.add(nextPeriodButton);
        } else {
            controls.add(new JLabel("类型："));
            controls.add(totalTypeButton);
            controls.add(incomeTypeButton);
            controls.add(expenseTypeButton);
        }
        head.add(controls, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);
        card.add(chart, BorderLayout.CENTER);
        return card;
    }

    private JPanel statusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(status, BorderLayout.CENTER);
        return panel;
    }

    private void wireActions() {
        refreshButton.addActionListener(event -> refresh());
        clearFiltersButton.addActionListener(event -> clearFilters());
        editButton.addActionListener(event -> editSelected());
        deleteButton.addActionListener(event -> deleteSelectedWithConfirmation());
        openRangeButton.addActionListener(event -> openRangeDialog());
        clearRangeButton.addActionListener(event -> clearOuterRange());
        previousPeriodButton.addActionListener(event -> stepPeriod(-1));
        nextPeriodButton.addActionListener(event -> stepPeriod(1));
        autoGranularityButton.addActionListener(event -> setGranularity(null));
        chartMode.addActionListener(event -> {
            if (updatingFilterControls == 0 && chartMode.getSelectedItem() instanceof ViewMode mode) {
                setGranularity(mode);
            }
        });
        totalTypeButton.addActionListener(event -> setMetric(CalendarMetric.TOTAL));
        incomeTypeButton.addActionListener(event -> setMetric(CalendarMetric.INCOME));
        expenseTypeButton.addActionListener(event -> setMetric(CalendarMetric.EXPENSE));
        typeFilter.addActionListener(event -> filtersChanged());
        keywordFilter.addActionListener(event -> filtersChanged());
        keywordFilter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                filtersChanged();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                filtersChanged();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                filtersChanged();
            }
        });
        sortOption.addActionListener(event -> filtersChanged());
        tagFilterList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                filtersChanged();
            }
        });
        categoryFilterList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                filtersChanged();
            }
        });
        billTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateAvailability();
            }
        });
    }

    private void filtersChanged() {
        requireEventDispatchThread();
        if (updatingFilterControls > 0) {
            return;
        }
        billTable.clearSelection();
        refresh();
        status.setText("筛选条件已更新。");
    }

    private void clearFilters() {
        typeFilter.setSelectedItem(TypeFilter.ALL);
        categoryFilterList.clearSelection();
        tagFilterList.clearSelection();
        keywordFilter.setText("");
        sortOption.setSelectedItem(SortOption.OCCURRED_DESC);
        billTable.clearSelection();
        refresh();
        status.setText("已清除公共筛选。");
    }

    private void openRangeDialog() {
        DualRangeDialog dialog = new DualRangeDialog(outerRange);
        DateRange applied = dialog.showAndApply();
        if (applied == null && !dialog.applied()) {
            return;
        }
        outerRange = applied;
        selection = SelectionState.none();
        refresh();
    }

    private void clearOuterRange() {
        outerRange = null;
        selection = SelectionState.none();
        refresh();
    }

    private void setGranularity(ViewMode mode) {
        if (statisticsView != null && statisticsView.singleDayForced()) {
            status.setText("单日范围固定按日展示。");
            return;
        }
        periodMode.setSelectedItem(mode);
        updatingFilterControls++;
        try {
            chartMode.setSelectedItem(mode);
        } finally {
            updatingFilterControls--;
        }
        selection = SelectionState.none();
        refresh();
    }

    private void setMetric(CalendarMetric metric) {
        typeFilter.setSelectedItem(switch (metric) {
            case INCOME -> TypeFilter.INCOME;
            case EXPENSE -> TypeFilter.EXPENSE;
            case TOTAL -> TypeFilter.ALL;
        });
        selection = SelectionState.none();
        refresh();
    }

    private void selectBar(com.starflow.domain.statistics.PeriodBucket bucket, BillType type) {
        boolean same = selection instanceof SelectionState.Bar bar
                && bar.bucketKey().equals(bucket.key())
                && typeFilter.getSelectedItem() == (type == BillType.INCOME
                        ? TypeFilter.INCOME : TypeFilter.EXPENSE);
        if (same) {
            selection = SelectionState.none();
            typeFilter.setSelectedItem(TypeFilter.ALL);
        } else {
            selection = new SelectionState.Bar(bucket.key(), bucket.range());
            typeFilter.setSelectedItem(type == BillType.INCOME ? TypeFilter.INCOME : TypeFilter.EXPENSE);
            anchorDate.setText(bucket.range().startInclusive().toString());
        }
        refresh();
    }

    private void selectDay(LocalDate date) {
        selection = new SelectionState.Day(date);
        anchorDate.setText(date.toString());
        refresh();
    }

    private void stepPeriod(int delta) {
        if (statisticsView == null || delta == 0) {
            return;
        }
        ViewMode mode = (ViewMode) periodMode.getSelectedItem();
        LocalDate anchor = statisticsView.clampedAnchorDate();
        if (mode == null) {
            mode = viewModeOf(statisticsView.effectiveGranularity());
        }
        anchor = switch (mode) {
            case YEAR -> anchor.plusYears(delta);
            case MONTH -> anchor.plusMonths(delta);
            case WEEK -> anchor.plusWeeks(delta);
        };
        anchorDate.setText(anchor.toString());
        selection = SelectionState.none();
        refresh();
    }

    private void clearSelection() {
        selection = SelectionState.none();
        refresh();
    }

    private void editSelected() {
        Bill bill = selectedBill();
        if (bill == null) {
            BillView view = selectedBillView();
            if (view != null) {
                status.setText("该账单尚未映射到账本实体；请刷新后重试。");
            } else {
                status.setText("请先选择一笔账单。");
            }
            return;
        }
        captureReturnContext();
        editAction.accept(bill);
    }

    private void deleteSelectedWithConfirmation() {
        Bill bill = selectedBill();
        if (bill == null && selectedBillView() != null) {
            status.setText("该账单尚未映射到账本实体；请刷新后重试。");
            return;
        }
        if (bill == null) {
            status.setText("请先选择一笔账单。");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "删除账单：" + bill.occurredAt().toLocalDate() + "  "
                        + Money.formatCent(bill.amountCent()) + "  "
                        + bill.merchantOrPurpose() + "？",
                "确认删除账单", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            deleteBill(bill, true);
        }
    }

    /** Exposed for deterministic tests; production always passes confirmed=true after dialog. */
    public void deleteBill(Bill bill, boolean confirmed) {
        requireEventDispatchThread();
        if (!confirmed || bill == null) {
            return;
        }
        if (billService == null) {
            status.setText("账单服务尚未接入；删除命令未提交。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null || busy) {
            return;
        }
        busy = true;
        state = UiState.BUSY;
        status.setText("正在删除账单……");
        updateAvailability();
        try {
            executor.execute(() -> {
                Result<CommandSuccess<Void>> result;
                try {
                    result = billService.delete(new DeleteBillCommand(bill.id(), snapshot.revision()));
                    if (result == null) {
                        result = Result.Failure.of(ErrorCode.INTERNAL_ERROR, "删除服务未返回结果。");
                    }
                } catch (RuntimeException exception) {
                    result = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                            "删除服务异常；列表未更新。", List.of(), null, null, exception);
                }
                Result<CommandSuccess<Void>> finalResult = result;
                SwingUtilities.invokeLater(() -> applyDeleteResult(finalResult));
            });
        } catch (RejectedExecutionException exception) {
            busy = false;
            state = UiState.ERROR;
            status.setText("删除任务无法启动。");
            updateAvailability();
            operationFinished.run();
        }
    }

    private void applyDeleteResult(Result<CommandSuccess<Void>> result) {
        requireEventDispatchThread();
        busy = false;
        if (result instanceof Result.Success<?> success) {
            refresh();
            String message = "账单已删除。";
            if (success.value() instanceof CommandSuccess<?> commandSuccess
                    && !commandSuccess.warnings().isEmpty()) {
                message += " 有 " + commandSuccess.warnings().size() + " 个通知警告。";
            }
            status.setText(message);
        } else {
            Result.Failure<?> failure = (Result.Failure<?>) result;
            if (failure.code() == ErrorCode.STALE_SNAPSHOT) {
                refresh();
                status.setText("数据已刷新；请重新确认后再次删除。");
            } else if (failure.code() == ErrorCode.NOT_FOUND) {
                refresh();
                status.setText("账单已不存在，列表已刷新。");
            } else {
                state = UiState.ERROR;
                status.setText(failure.message());
            }
        }
        updateAvailability();
        operationFinished.run();
    }

    private void initializePeriodState() {
        AppSnapshot snapshot = snapshotSource.get();
        ViewMode mode = snapshot == null ? ViewMode.MONTH
                : snapshot.data().settings().lastViewMode();
        LocalDate anchor = snapshot == null ? LocalDate.now()
                : snapshot.data().settings().lastSelectedDate();
        periodMode.setSelectedItem(mode);
        anchorDate.setText(anchor.toString());
    }

    private void refreshFilterOptions() {
        AppSnapshot snapshot = snapshotSource.get();
        List<UUID> selectedCategoryIds = categoryFilterList.getSelectedValuesList().stream()
                .map(CategoryFilter::categoryId).filter(Objects::nonNull).toList();
        List<Category> availableCategories = snapshot == null ? List.of()
                : snapshot.data().categories().stream()
                        .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList();
        if (!sameCategories(categoryFilterModel, availableCategories)) {
            categoryFilterModel.clear();
            availableCategories.forEach(category -> categoryFilterModel.addElement(
                    new CategoryFilter(category.id(), category.name())));
        }
        if (!selectedCategoryIds.isEmpty()) {
            for (int index = 0; index < categoryFilterModel.size(); index++) {
                if (selectedCategoryIds.contains(categoryFilterModel.get(index).categoryId())) {
                    categoryFilterList.addSelectionInterval(index, index);
                }
            }
        }

        List<UUID> selectedTags = tagFilterList.getSelectedValuesList().stream()
                .map(Tag::id)
                .toList();
        List<Tag> availableTags = snapshot == null ? List.of()
                : snapshot.data().tags().stream()
                        .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList();
        if (sameTags(tagFilterModel, availableTags)
                && selectedTags.equals(tagFilterList.getSelectedValuesList().stream().map(Tag::id).toList())) {
            return;
        }
        tagFilterModel.clear();
        availableTags.forEach(tagFilterModel::addElement);
        if (!selectedTags.isEmpty()) {
            for (int index = 0; index < tagFilterModel.size(); index++) {
                if (selectedTags.contains(tagFilterModel.get(index).id())) {
                    tagFilterList.addSelectionInterval(index, index);
                }
            }
        }
    }

    private static boolean sameCategories(DefaultListModel<CategoryFilter> model,
                                             List<Category> categories) {
        if (model.size() != categories.size()) {
            return false;
        }
        for (int index = 0; index < categories.size(); index++) {
            if (!categories.get(index).id().equals(model.get(index).categoryId())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameTags(DefaultListModel<Tag> model, List<Tag> tags) {
        if (model.size() != tags.size()) {
            return false;
        }
        for (int index = 0; index < tags.size(); index++) {
            if (!model.get(index).id().equals(tags.get(index).id())) {
                return false;
            }
        }
        return true;
    }

    private void selectCategory(UUID categoryId) {
        categoryFilterList.clearSelection();
        if (categoryId == null) {
            return;
        }
        for (int index = 0; index < categoryFilterModel.size(); index++) {
            if (categoryId.equals(categoryFilterModel.get(index).categoryId())) {
                categoryFilterList.addSelectionInterval(index, index);
                return;
            }
        }
    }

    private boolean hasActiveFilters() {
        return typeFilter.getSelectedItem() != TypeFilter.ALL
                || !categoryFilterList.getSelectedValuesList().isEmpty()
                || !tagFilterList.getSelectedValuesList().isEmpty()
                || !keywordFilter.getText().isBlank();
    }

    private boolean matchesCurrentFilter(Bill bill) {
        BillQuery query = currentQuery();
        if (!query.types().isEmpty() && !query.types().contains(bill.type())) {
            return false;
        }
        if (!query.categoryIds().isEmpty() && !query.categoryIds().contains(bill.categoryId())) {
            return false;
        }
        if (!query.tagIds().isEmpty() && bill.tagIds().stream().noneMatch(query.tagIds()::contains)) {
            return false;
        }
        if (!query.keyword().isEmpty()) {
            AppSnapshot snapshot = snapshotSource.get();
            Category category = snapshot == null ? null : snapshot.categoriesById().get(bill.categoryId());
            StringBuilder haystack = new StringBuilder(bill.merchantOrPurpose()).append(' ').append(bill.note());
            if (category != null) {
                haystack.append(' ').append(category.name());
            }
            if (snapshot != null) {
                for (UUID tagId : bill.tagIds()) {
                    Tag tag = snapshot.tagsById().get(tagId);
                    if (tag != null) {
                        haystack.append(' ').append(tag.name());
                    }
                }
            }
            if (!haystack.toString().toLowerCase(Locale.ROOT).contains(query.keyword().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    private Bill selectedBill() {
        BillView selectedView = selectedBillView();
        if (selectedView == null) {
            return null;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return null;
        }
        return snapshot.data().bills().stream()
                .filter(bill -> bill.id().equals(selectedView.id()))
                .findFirst()
                .orElse(null);
    }

    private BillView selectedBillView() {
        int row = billTable.getSelectedRow();
        return row < 0 || row >= visibleBillViews.size() ? null : visibleBillViews.get(row);
    }

    private LocalDate parseAnchorDateOrToday() {
        try {
            return LocalDate.parse(anchorDate.getText().trim());
        } catch (DateTimeParseException exception) {
            return LocalDate.now();
        }
    }

    private void updateAvailability() {
        boolean enabled = !busy;
        refreshButton.setEnabled(enabled);
        clearFiltersButton.setEnabled(enabled);
        editButton.setEnabled(enabled && (selectedBill() != null || selectedBillView() != null));
        deleteButton.setEnabled(enabled && billService != null && selectedBill() != null);
        periodMode.setEnabled(enabled);
        anchorDate.setEnabled(enabled);
        typeFilter.setEnabled(enabled);
        categoryFilterList.setEnabled(enabled);
        tagFilterList.setEnabled(enabled);
        keywordFilter.setEnabled(enabled);
        sortOption.setEnabled(enabled);
    }

    private static String occurredAtLabel(Bill bill) {
        return occurredAtLabel(bill.occurredAt(), bill.timePrecision());
    }

    private static String occurredAtLabel(java.time.LocalDateTime occurredAt, TimePrecision precision) {
        LocalDate date = occurredAt.toLocalDate();
        return precision == TimePrecision.DATE ? date.toString() : date + " " + occurredAt.toLocalTime();
    }

    private static String paymentLabel(PaymentMethod paymentMethod) {
        return paymentMethod == null ? "" : paymentMethod.name();
    }

    private enum TypeFilter {
        ALL("全部", null),
        INCOME("收入", BillType.INCOME),
        EXPENSE("支出", BillType.EXPENSE);

        private final String label;
        private final BillType type;

        TypeFilter(String label, BillType type) {
            this.label = label;
            this.type = type;
        }

        BillType type() {
            return type;
        }

        static TypeFilter from(BillType type) {
            if (type == null) {
                return ALL;
            }
            return type == BillType.INCOME ? INCOME : EXPENSE;
        }

        static TypeFilter from(BillQuery query) {
            java.util.Set<BillType> types = query == null ? java.util.Set.of() : query.types();
            if (types.isEmpty() || types.size() == BillType.values().length) {
                return ALL;
            }
            return types.contains(BillType.INCOME) ? INCOME : EXPENSE;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private record CategoryFilter(UUID categoryId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private enum SortOption {
        OCCURRED_DESC("最新发生", BillSortKey.OCCURRED_DESC),
        OCCURRED_ASC("最早发生", BillSortKey.OCCURRED_ASC),
        CREATED_DESC("最近添加", BillSortKey.CREATED_DESC),
        AMOUNT_DESC("金额从高到低", BillSortKey.AMOUNT_DESC),
        AMOUNT_ASC("金额从低到高", BillSortKey.AMOUNT_ASC);

        private final String label;
        private final BillSortKey sortKey;

        SortOption(String label, BillSortKey sortKey) {
            this.label = label;
            this.sortKey = sortKey;
        }

        BillSortKey sortKey() {
            return sortKey;
        }

        static SortOption from(BillSortKey key) {
            for (SortOption option : values()) {
                if (option.sortKey == key) {
                    return option;
                }
            }
            return OCCURRED_DESC;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final class DualRangeDialog {
        private final JDialog dialog;
        private LocalDate draftStart;
        private LocalDate draftEnd;
        private int leftYear;
        private int leftMonth;
        private boolean applied;
        private boolean reverseReset;
        private DateRange result;
        private final JPanel calendars = new JPanel(new GridLayout(1, 2, 18, 0));
        private final JLabel summary = new JLabel();
        private final JButton apply = new JButton("应用日期范围");
        private final JButton clearDraft = new JButton("清空");

        private DualRangeDialog(DateRange initial) {
            dialog = new JDialog(SwingUtilities.getWindowAncestor(BillsView.this), "选择日期范围",
                    JDialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            if (initial != null) {
                draftStart = initial.startInclusive();
                draftEnd = initial.endExclusive().minusDays(1);
                leftYear = draftStart.getYear();
                leftMonth = draftStart.getMonthValue();
            } else {
                LocalDate today = LocalDate.now();
                leftYear = today.minusMonths(1).getYear();
                leftMonth = today.minusMonths(1).getMonthValue();
            }
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
            JPanel head = new JPanel(new BorderLayout());
            head.add(new JLabel("选择日期范围（草稿仅在应用后生效）"), BorderLayout.WEST);
            head.add(clearDraft, BorderLayout.EAST);
            root.add(head, BorderLayout.NORTH);
            root.add(calendars, BorderLayout.CENTER);
            JPanel footer = new JPanel(new BorderLayout(8, 0));
            summary.setForeground(new java.awt.Color(0x6E6E73));
            footer.add(summary, BorderLayout.CENTER);
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            JButton cancel = new JButton("取消");
            cancel.addActionListener(event -> dialog.dispose());
            apply.addActionListener(event -> {
                if (draftStart != null && draftEnd == null) {
                    return;
                }
                applied = true;
                result = draftStart == null ? null : new DateRange(draftStart, draftEnd.plusDays(1));
                dialog.dispose();
            });
            buttons.add(cancel);
            buttons.add(apply);
            footer.add(buttons, BorderLayout.EAST);
            root.add(footer, BorderLayout.SOUTH);
            clearDraft.addActionListener(event -> {
                draftStart = null;
                draftEnd = null;
                reverseReset = false;
                repaint();
            });
            dialog.setContentPane(root);
            dialog.setSize(760, 560);
            dialog.setLocationRelativeTo(BillsView.this);
            repaint();
        }

        private DateRange showAndApply() {
            dialog.setVisible(true);
            return result;
        }

        private boolean applied() {
            return applied;
        }

        private void repaint() {
            calendars.removeAll();
            calendars.add(monthPane(leftYear, leftMonth, -1));
            LocalDate right = LocalDate.of(leftYear, leftMonth, 1).plusMonths(1);
            calendars.add(monthPane(right.getYear(), right.getMonthValue(), 1));
            if (reverseReset) {
                summary.setText("请重新选择起点");
                summary.setForeground(new java.awt.Color(0xC27A18));
            } else if (draftStart == null) {
                summary.setText("已选：全范围（点击应用日期范围生效）");
                summary.setForeground(new java.awt.Color(0x6E6E73));
            } else if (draftEnd == null) {
                summary.setText("已选：" + draftStart + " → 请选择终点");
                summary.setForeground(new java.awt.Color(0x0071E3));
            } else {
                summary.setText("已选：" + draftStart + " → " + draftEnd);
                summary.setForeground(new java.awt.Color(0x6E6E73));
            }
            apply.setEnabled(draftStart == null || draftEnd != null);
            calendars.revalidate();
            calendars.repaint();
        }

        private JPanel monthPane(int year, int month, int side) {
            JPanel pane = new JPanel(new BorderLayout(0, 6));
            JPanel head = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
            JButton prev = new JButton("‹");
            JButton next = new JButton("›");
            JLabel title = new JLabel("%d年%02d月".formatted(year, month));
            prev.addActionListener(event -> moveMonth(side, -1));
            next.addActionListener(event -> moveMonth(side, 1));
            head.add(prev);
            head.add(title);
            head.add(next);
            pane.add(head, BorderLayout.NORTH);
            JPanel grid = new JPanel(new GridLayout(0, 7, 2, 2));
            for (String weekday : List.of("日", "一", "二", "三", "四", "五", "六")) {
                JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                label.setForeground(new java.awt.Color(0x86868B));
                grid.add(label);
            }
            LocalDate first = LocalDate.of(year, month, 1);
            int offset = first.getDayOfWeek().getValue() % 7;
            for (int index = 0; index < offset; index++) {
                grid.add(new JLabel());
            }
            for (int day = 1; day <= first.lengthOfMonth(); day++) {
                LocalDate date = first.withDayOfMonth(day);
                JButton button = new JButton(Integer.toString(day));
                button.setMargin(new java.awt.Insets(2, 2, 2, 2));
                button.setFocusable(true);
                boolean future = date.isAfter(LocalDate.now());
                if (future) {
                    button.setEnabled(false);
                    button.setForeground(new java.awt.Color(0xC7C7CC));
                }
                boolean selected = date.equals(draftStart) || date.equals(draftEnd);
                boolean inRange = draftStart != null && draftEnd != null
                        && !date.isBefore(draftStart) && !date.isAfter(draftEnd);
                if (selected) {
                    button.setBackground(new java.awt.Color(0x0071E3));
                    button.setForeground(java.awt.Color.WHITE);
                    button.setOpaque(true);
                } else if (inRange) {
                    button.setBackground(new java.awt.Color(0xEAF3FF));
                    button.setOpaque(true);
                }
                button.addActionListener(event -> chooseDay(date));
                grid.add(button);
            }
            while (grid.getComponentCount() < 49) {
                grid.add(new JLabel());
            }
            pane.add(grid, BorderLayout.CENTER);
            return pane;
        }

        private void moveMonth(int side, int delta) {
            LocalDate left = LocalDate.of(leftYear, leftMonth, 1).plusMonths(delta);
            leftYear = left.getYear();
            leftMonth = left.getMonthValue();
            repaint();
        }

        private void chooseDay(LocalDate date) {
            if (date.isAfter(LocalDate.now())) {
                return;
            }
            reverseReset = false;
            if (draftStart == null) {
                draftStart = date;
                draftEnd = null;
            } else if (draftEnd == null) {
                if (date.isBefore(draftStart)) {
                    draftStart = null;
                    draftEnd = null;
                    reverseReset = true;
                } else {
                    draftEnd = date;
                }
            } else if (date.isBefore(draftStart)) {
                draftStart = date;
            } else if (date.isAfter(draftEnd)) {
                draftEnd = date;
            } else {
                draftStart = date;
                draftEnd = null;
            }
            repaint();
        }
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("账单页必须在 EDT 上创建和更新。");
        }
    }
}
