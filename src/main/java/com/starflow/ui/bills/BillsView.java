package com.starflow.ui.bills;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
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
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsContext;
import com.starflow.application.statistics.StatisticsService;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.validation.Money;
import com.starflow.ui.UiState;
import com.starflow.ui.component.statistics.AnnualHeatmapListener;
import com.starflow.ui.component.statistics.AnnualHeatmapPanel;
import com.starflow.ui.component.statistics.OverviewBarChartListener;
import com.starflow.ui.component.statistics.OverviewBarChartPanel;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.navigation.ReturnContext;
import com.starflow.ui.theme.UiTokens;

/**
 * BILLS 页面。查询、排序、分桶、合计和日期分组只消费 StatisticsService 返回的冻结 DTO，
 * 页面不遍历原始账单另算一套统计结果。
 */
public final class BillsView extends JPanel {

    private final Supplier<AppSnapshot> snapshotSource;
    private final BillService billService;
    private final StatisticsService statisticsService;
    private final ExecutorService executor;
    private final Consumer<Bill> editAction;
    private final DefaultListModel<Tag> tagFilterModel = new DefaultListModel<>();
    private final JList<Tag> tagFilterList = new JList<>(tagFilterModel);
    private final DefaultListModel<CategoryFilter> categoryFilterModel = new DefaultListModel<>();
    private final JList<CategoryFilter> categoryFilterList = new JList<>(categoryFilterModel);
    private final JComboBox<ViewMode> periodMode = new JComboBox<>(ViewMode.values());
    private final JTextField anchorDate = new JTextField(10);
    private final JButton totalTypeButton = new JButton("总");
    private final JButton incomeTypeButton = new JButton("收");
    private final JButton expenseTypeButton = new JButton("支");
    private final JComboBox<SortOption> sortOption = new JComboBox<>(SortOption.values());
    private final JTextField keywordFilter = new JTextField(14);
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"日期", "类型", "金额", "分类", "标签", "用途", "支付方式", "备注"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable billTable = new JTable(tableModel);
    private final JLabel outerSummary = new JLabel("范围汇总：准备中。");
    private final JLabel selectionTotal = new JLabel("当前选中范围合计：准备中。");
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
    private final JPanel pageContent = new JPanel(new BorderLayout(0, 12));
    private final JScrollPane pageScroll = new JScrollPane(pageContent);
    private final JPanel dateRail = new JPanel();
    private final JLabel flatModeNotice = new JLabel(" ");
    private final OverviewBarChartPanel overviewChart;
    private final AnnualHeatmapPanel heatmap;
    private UiState state = UiState.EMPTY;
    private boolean busy;
    private int updatingFilterControls;
    private Runnable operationFinished = () -> { };
    private List<BillView> visibleBillViews = List.of();
    private List<DateGroupView> visibleDateGroups = List.of();
    private StatisticsView statisticsView;
    private DateRange outerRange;
    private SelectionState selection = SelectionState.none();
    private Set<BillType> typeFilters = Set.of();
    private UUID importBatchFilter;
    private ReturnContext<BillsPageState> pendingReturnContext;

    public BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
                     Consumer<Bill> editAction) {
        this(snapshotSource, billService, editAction, new QueryService() {
            @Override
            public List<BillView> query(AppSnapshot snapshot, BillQuery query,
                                        com.starflow.domain.statistics.DateRange range,
                                        BillSortKey sortKey) {
                throw new UnsupportedOperationException("BillsView requires StatisticsService");
            }

            @Override
            public List<com.starflow.application.query.ImportBatchSummaryView> listImportBatches(
                    AppSnapshot snapshot) {
                return List.of();
            }
        }, new StatisticsService() {
            @Override
            public StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context,
                                            LocalDate today) {
                throw new IllegalStateException("BillsView requires StatisticsService");
            }

            @Override
            public com.starflow.application.statistics.EntryOverviewView calculateEntryOverview(
                    AppSnapshot snapshot, LocalDate today, int recentLimit) {
                throw new IllegalStateException("BillsView requires StatisticsService");
            }
        });
    }

    public BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
                     Consumer<Bill> editAction, QueryService queryService,
                     StatisticsService statisticsService) {
        this(snapshotSource, billService, editAction, statisticsService,
                Executors.newSingleThreadExecutor(task -> {
                    Thread thread = new Thread(task, "starflow-bills-background");
                    thread.setDaemon(true);
                    return thread;
                }));
        Objects.requireNonNull(queryService, "queryService");
    }

    BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
              Consumer<Bill> editAction, StatisticsService statisticsService,
              ExecutorService executor) {
        super(new BorderLayout(0, 10));
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.billService = billService;
        this.statisticsService = Objects.requireNonNull(statisticsService, "statisticsService");
        this.editAction = Objects.requireNonNull(editAction, "editAction");
        this.executor = Objects.requireNonNull(executor, "executor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        tagFilterList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tagFilterList.setVisibleRowCount(4);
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
        pageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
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
        visibleBillViews = List.of();
        visibleDateGroups = List.of();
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
        try {
            statisticsView = statisticsService.calculate(snapshot,
                    new StatisticsContext(outerRange, (ViewMode) periodMode.getSelectedItem(),
                            parseAnchorDateOrToday(), currentQuery(), selection, currentSortKey()),
                    today());
            renderStatistics(statisticsView);
            state = statisticsView.list().isEmpty() ? UiState.EMPTY : UiState.READY;
            emptyState.setText(statisticsView.list().isEmpty()
                    ? statisticsView.hasAnyActiveFilter()
                    ? "没有符合当前筛选的账单；可清除筛选。"
                    : "当前周期还没有账单；可去记一笔。"
                    : "");
        } catch (RuntimeException exception) {
            state = UiState.ERROR;
            clearSummaries();
            emptyState.setText("账单查询失败；请刷新后重试。");
            status.setText("账单查询失败：" + exception.getMessage());
            updateAvailability();
            return;
        }
        updateAvailability();
    }

    private void renderStatistics(StatisticsView view) {
        visibleBillViews = view.list();
        visibleDateGroups = view.dateGroups();
        renderRows(view);
        renderStatisticsSummary(view);
        renderCharts(view);
        syncGranularityControls(view);
        renderDateRail(view);
    }

    private void renderStatisticsSummary(StatisticsView view) {
        outerRangeLabel.setText("时间范围：" + rangeLabel(view.effectiveOuterRange()));
        clearRangeButton.setEnabled(view.customOuterRange());
        outerSummary.setText("范围 " + rangeLabel(view.effectiveOuterRange())
                + " ｜ 收入 " + Money.formatCent(view.outerSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.outerSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.outerSummary().balanceCent()));
        selectionTotal.setText("当前选中范围 " + rangeLabel(view.activeListRange())
                + " ｜ 收入 " + Money.formatCent(view.subRangeSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.subRangeSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.subRangeSummary().balanceCent()));
    }

    private void clearSummaries() {
        outerSummary.setText("范围汇总：准备中。");
        selectionTotal.setText("当前选中范围合计：准备中。");
    }

    private void renderRows(StatisticsView view) {
        if (view.flatMode()) {
            view.list().forEach(this::addBillRow);
        } else {
            for (DateGroupView group : view.dateGroups()) {
                tableModel.addRow(new Object[]{
                        group.date() + "  " + relativeDay(group.date()) + "  " + group.bills().size() + " 笔",
                        "", "", "", "", "", "", ""});
                group.bills().forEach(this::addBillRow);
            }
        }
    }

    private void addBillRow(BillView bill) {
        tableModel.addRow(new Object[]{
                occurredAtLabel(bill.occurredAt(), bill.timePrecision()),
                bill.type(), Money.formatCent(bill.amountCent()),
                bill.categoryName(), String.join("、", bill.tagNames()),
                bill.merchantOrPurpose(), paymentLabel(bill.paymentMethod()), bill.note()
        });
    }

    private BillQuery currentQuery() {
        Set<UUID> categories = categoryFilterList.getSelectedValuesList().stream()
                .map(CategoryFilter::categoryId).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> tags = tagFilterList.getSelectedValuesList().stream().map(Tag::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new BillQuery(typeFilters, categories, tags, keywordFilter.getText(), importBatchFilter);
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
        heatmap.render(view, selection, today());
        chartSubtitle.setText(view.periodWindow().title());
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
            periodMode.setSelectedItem(mode);
            periodMode.setEnabled(!view.singleDayForced());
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
        button.setBackground(active ? UiTokens.BRAND : UiTokens.ELEVATED_BG);
        button.setForeground(active ? Color.WHITE : UiTokens.TEXT_PRIMARY);
    }

    private void renderDateRail(StatisticsView view) {
        dateRail.removeAll();
        flatModeNotice.setText(view.flatMode() ? "按金额排序时不按日期分组" : " ");
        if (view.flatMode()) {
            dateRail.revalidate();
            dateRail.repaint();
            return;
        }
        LocalDate previous = null;
        for (DateGroupView group : view.dateGroups()) {
            LocalDate date = group.date();
            JButton marker = new JButton(String.valueOf(date.getDayOfMonth()));
            marker.setBorder(BorderFactory.createEmptyBorder(1, 4, 1, 4));
            marker.setContentAreaFilled(false);
            marker.setForeground(UiTokens.TEXT_TERTIARY);
            marker.setToolTipText(date + " · " + group.bills().size() + " 笔 · 支出 "
                    + Money.formatCent(group.expenseCent()));
            marker.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            marker.addActionListener(event -> scrollToDate(date));
            if (previous != null && previous.getMonthValue() != date.getMonthValue()) {
                dateRail.add(Box.createVerticalStrut(6));
            }
            dateRail.add(marker);
            previous = date;
        }
        dateRail.revalidate();
        dateRail.repaint();
    }

    private void scrollToDate(LocalDate date) {
        int row = 0;
        for (DateGroupView group : visibleDateGroups) {
            if (group.date().equals(date)) {
                break;
            }
            row += 1 + group.bills().size();
        }
        if (row < tableModel.getRowCount()) {
            java.awt.Rectangle rect = billTable.getCellRect(row, 0, true);
            java.awt.Point point = SwingUtilities.convertPoint(billTable, rect.x, rect.y, pageContent);
            pageScroll.getVerticalScrollBar().setValue(Math.max(0, point.y));
            status.setText("已定位到 " + date + "。");
        }
    }

    private void restoreWorkingState(BillsPageState pageState) {
        outerRange = pageState.outerRange();
        selection = pageState.selection();
        anchorDate.setText(pageState.anchorDate().toString());
        periodMode.setSelectedItem(pageState.granularityOverride());
        typeFilters = Set.copyOf(pageState.query().types());
        importBatchFilter = pageState.query().importBatchId();
        refreshFilterOptions();
        selectCategories(pageState.query().categoryIds());
        selectTags(pageState.query().tagIds());
        keywordFilter.setText(pageState.query().keyword());
        sortOption.setSelectedItem(SortOption.from(pageState.sortKey()));
        billTable.clearSelection();
        pageScroll.getVerticalScrollBar().setValue(pageState.scrollPosition());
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
        return snapshot.data().bills().stream().filter(bill -> bill.id().equals(selectedView.id()))
                .findFirst().orElse(null);
    }

    private BillView selectedBillView() {
        int row = billTable.getSelectedRow();
        if (row < 0 || row >= tableModel.getRowCount()) {
            return null;
        }
        if (visibleDateGroups.isEmpty()) {
            return row < visibleBillViews.size() ? visibleBillViews.get(row) : null;
        }
        int cursor = 0;
        for (DateGroupView group : visibleDateGroups) {
            cursor++;
            for (BillView bill : group.bills()) {
                if (cursor == row) {
                    return bill;
                }
                cursor++;
            }
        }
        return null;
    }

    private LocalDate parseAnchorDateOrToday() {
        try {
            return LocalDate.parse(anchorDate.getText().trim());
        } catch (DateTimeParseException exception) {
            return today();
        }
    }

    private void updateAvailability() {
        boolean enabled = !busy;
        refreshButton.setEnabled(enabled);
        clearFiltersButton.setEnabled(enabled);
        editButton.setEnabled(enabled && selectedBillView() != null);
        deleteButton.setEnabled(enabled && billService != null && selectedBill() != null);
        periodMode.setEnabled(enabled);
        anchorDate.setEnabled(enabled);
        categoryFilterList.setEnabled(enabled);
        tagFilterList.setEnabled(enabled);
        keywordFilter.setEnabled(enabled);
        sortOption.setEnabled(enabled);
        openRangeButton.setEnabled(enabled);
        clearRangeButton.setEnabled(enabled && outerRange != null);
        styleTypeButton(totalTypeButton, typeFilters.isEmpty());
        styleTypeButton(incomeTypeButton, typeFilters.contains(BillType.INCOME));
        styleTypeButton(expenseTypeButton, typeFilters.contains(BillType.EXPENSE));
    }

    private static String occurredAtLabel(java.time.LocalDateTime occurredAt, TimePrecision precision) {
        LocalDate date = occurredAt.toLocalDate();
        return precision == TimePrecision.DATE ? date.toString() : date + " " + occurredAt.toLocalTime();
    }

    private static String paymentLabel(PaymentMethod paymentMethod) {
        return paymentMethod == null ? "" : paymentMethod.name();
    }

    private static String relativeDay(LocalDate date) {
        LocalDate today = LocalDate.now();
        if (date.equals(today)) {
            return "今天";
        }
        if (date.equals(today.minusDays(1))) {
            return "昨天";
        }
        return date.getMonthValue() + "月" + date.getDayOfMonth() + "日";
    }

    private void clearFilters() {
        typeFilters = Set.of();
        categoryFilterList.clearSelection();
        tagFilterList.clearSelection();
        keywordFilter.setText("");
        importBatchFilter = null;
        sortOption.setSelectedItem(SortOption.OCCURRED_DESC);
        billTable.clearSelection();
        refresh();
        status.setText("已清除公共筛选。");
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

    private void setMetric(CalendarMetric metric) {
        typeFilters = switch (metric) {
            case INCOME -> Set.of(BillType.INCOME);
            case EXPENSE -> Set.of(BillType.EXPENSE);
            case TOTAL -> Set.of();
        };
        selection = SelectionState.none();
        refresh();
    }

    private void setGranularity(ViewMode mode) {
        if (statisticsView != null && statisticsView.singleDayForced()) {
            status.setText("单日范围固定按日展示。");
            return;
        }
        periodMode.setSelectedItem(mode);
        selection = SelectionState.none();
        refresh();
    }

    private void selectBar(com.starflow.domain.statistics.PeriodBucket bucket, BillType type) {
        boolean same = selection instanceof SelectionState.Bar bar
                && bar.bucketKey().equals(bucket.key()) && typeFilters.equals(Set.of(type));
        selection = same ? SelectionState.none() : new SelectionState.Bar(bucket.key(), bucket.range());
        typeFilters = same ? Set.of() : Set.of(type);
        if (!same) {
            anchorDate.setText(bucket.range().startInclusive().toString());
        }
        refresh();
    }

    private void selectDay(LocalDate date) {
        selection = selection instanceof SelectionState.Day day && day.date().equals(date)
                ? SelectionState.none() : new SelectionState.Day(date);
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

    private void refreshFilterOptions() {
        AppSnapshot snapshot = snapshotSource.get();
        List<Category> availableCategories = snapshot == null ? List.of()
                : snapshot.data().categories().stream()
                        .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList();
        if (!sameCategories(categoryFilterModel, availableCategories)) {
            Set<UUID> selected = selectedCategoryIds();
            categoryFilterModel.clear();
            availableCategories.forEach(category ->
                    categoryFilterModel.addElement(new CategoryFilter(category.id(), category.name())));
            selectCategories(selected);
        }
        List<Tag> availableTags = snapshot == null ? List.of()
                : snapshot.data().tags().stream()
                        .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList();
        if (!sameTags(tagFilterModel, availableTags)) {
            Set<UUID> selected = selectedTagIds();
            tagFilterModel.clear();
            availableTags.forEach(tagFilterModel::addElement);
            selectTags(selected);
        }
    }

    private Set<UUID> selectedCategoryIds() {
        return categoryFilterList.getSelectedValuesList().stream().map(CategoryFilter::categoryId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Set<UUID> selectedTagIds() {
        return tagFilterList.getSelectedValuesList().stream().map(Tag::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void selectCategories(Set<UUID> ids) {
        categoryFilterList.clearSelection();
        for (int index = 0; index < categoryFilterModel.size(); index++) {
            if (ids.contains(categoryFilterModel.get(index).categoryId())) {
                categoryFilterList.addSelectionInterval(index, index);
            }
        }
    }

    private void selectTags(Set<UUID> ids) {
        tagFilterList.clearSelection();
        for (int index = 0; index < tagFilterModel.size(); index++) {
            if (ids.contains(tagFilterModel.get(index).id())) {
                tagFilterList.addSelectionInterval(index, index);
            }
        }
    }

    private static boolean sameCategories(DefaultListModel<CategoryFilter> model, List<Category> categories) {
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

    private void initializePeriodState() {
        AppSnapshot snapshot = snapshotSource.get();
        periodMode.setSelectedItem(snapshot == null ? ViewMode.MONTH
                : snapshot.data().settings().lastViewMode());
        anchorDate.setText((snapshot == null ? LocalDate.now()
                : snapshot.data().settings().lastSelectedDate()).toString());
    }

    private void editSelected() {
        Bill bill = selectedBill();
        if (bill == null) {
            status.setText("请先选择一笔账单。");
            return;
        }
        EditBillDialog dialog = new EditBillDialog(bill);
        dialog.showDialog();
    }

    private void deleteSelectedWithConfirmation() {
        Bill bill = selectedBill();
        if (bill == null) {
            status.setText("请先选择一笔账单。");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "删除账单：" + bill.occurredAt().toLocalDate() + "  "
                        + Money.formatCent(bill.amountCent()) + "  " + bill.merchantOrPurpose() + "？",
                "确认删除账单", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            deleteBill(bill, true);
        }
    }

    public void showSavedButNotVisible(Bill bill) {
        requireEventDispatchThread();
        if (bill == null) {
            return;
        }
        refresh();
        boolean visible = visibleBillViews.stream().anyMatch(view -> view.id().equals(bill.id()));
        status.setText(visible ? "账单已保存，并且仍符合当前筛选。"
                : "账单已保存，但不符合当前筛选；可清除筛选后查看。");
    }

    public void dispose() {
        executor.shutdownNow();
    }

    public void deleteBill(Bill bill, boolean confirmed) {
        requireEventDispatchThread();
        if (!confirmed || bill == null || billService == null) {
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
        if (result instanceof Result.Success<?>) {
            refresh();
            status.setText("账单已删除。");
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
        periodMode.addActionListener(event -> {
            if (updatingFilterControls == 0) {
                selection = SelectionState.none();
                refresh();
            }
        });
        totalTypeButton.addActionListener(event -> setMetric(CalendarMetric.TOTAL));
        incomeTypeButton.addActionListener(event -> setMetric(CalendarMetric.INCOME));
        expenseTypeButton.addActionListener(event -> setMetric(CalendarMetric.EXPENSE));
        keywordFilter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) {
                filtersChanged();
            }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) {
                filtersChanged();
            }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) {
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

    private JPanel header() {
        JPanel outer = new JPanel(new BorderLayout(0, 10));
        outer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(14, 18, 14, 18)));
        outer.setBackground(UiTokens.ELEVATED_BG);
        JPanel titleRow = new JPanel(new BorderLayout());
        JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleLeft.setOpaque(false);
        JLabel title = new JLabel("账单详细");
        title.setFont(UiTokens.uiFont(24, java.awt.Font.BOLD));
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
        summaries.add(outerSummary);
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
        JPanel charts = new JPanel(new GridLayout(1, 2, 12, 0));
        charts.add(chartCard("总览柱状图", overviewChart, true));
        charts.add(chartCard("每日消费热力点阵", heatmap, false));
        charts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 360));

        JPanel filters = new JPanel(new GridLayout(0, 2, 6, 4));
        filters.setBorder(BorderFactory.createTitledBorder("公共筛选"));
        filters.add(new JLabel("粒度"));
        filters.add(periodMode);
        filters.add(new JLabel("锚点日期"));
        filters.add(anchorDate);
        filters.add(new JLabel("类型"));
        filters.add(typeButtons());
        filters.add(new JLabel("分类"));
        filters.add(new JScrollPane(categoryFilterList));
        filters.add(new JLabel("关键词"));
        filters.add(keywordFilter);
        filters.add(new JLabel("标签"));
        filters.add(new JScrollPane(tagFilterList));
        filters.add(new JLabel("排序"));
        filters.add(sortOption);
        filters.add(clearFiltersButton);

        JPanel listPanel = new JPanel(new BorderLayout());
        listPanel.add(flatModeNotice, BorderLayout.NORTH);
        billTable.setFillsViewportHeight(false);
        billTable.setPreferredScrollableViewportSize(new Dimension(900, Math.max(320,
                billTable.getRowCount() * billTable.getRowHeight() + 32)));
        listPanel.add(billTable, BorderLayout.CENTER);
        listPanel.add(emptyState, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, filters, listPanel);
        split.setResizeWeight(0.25);
        split.setBorder(BorderFactory.createEmptyBorder());

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.add(charts);
        content.add(Box.createVerticalStrut(12));
        content.add(split);
        split.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        dateRail.setLayout(new BoxLayout(dateRail, BoxLayout.Y_AXIS));
        dateRail.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 2));
        dateRail.setPreferredSize(new Dimension(40, 0));
        JPanel page = new JPanel(new BorderLayout());
        page.add(content, BorderLayout.CENTER);
        page.add(dateRail, BorderLayout.EAST);
        return page;
    }

    private JPanel typeButtons() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        panel.setOpaque(false);
        panel.add(totalTypeButton);
        panel.add(incomeTypeButton);
        panel.add(expenseTypeButton);
        return panel;
    }

    private JPanel chartCard(String title, JPanel chart, boolean bar) {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        card.setBackground(UiTokens.ELEVATED_BG);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        JLabel heading = new JLabel(title);
        heading.setFont(UiTokens.uiFont(15, java.awt.Font.BOLD));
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
            controls.add(new JLabel("收 / 支 / 总与公共筛选同步"));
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

    private static String rangeLabel(DateRange range) {
        return range == null ? "全范围"
                : range.startInclusive() + " → " + range.endExclusive().minusDays(1);
    }

    private LocalDate today() {
        return LocalDate.now();
    }

    int rowCountForTest() {
        return tableModel.getRowCount();
    }

    int billRowCountForTest() {
        return visibleBillViews.size();
    }

    void selectBillForTest(UUID billId) {
        int row = 0;
        if (visibleDateGroups.isEmpty()) {
            row = visibleBillViews.stream().map(BillView::id).toList().indexOf(billId);
        } else {
            for (DateGroupView group : visibleDateGroups) {
                row++;
                for (BillView bill : group.bills()) {
                    if (bill.id().equals(billId)) {
                        billTable.setRowSelectionInterval(row, row);
                        return;
                    }
                    row++;
                }
            }
            row = -1;
        }
        if (row >= 0) {
            billTable.setRowSelectionInterval(row, row);
        }
    }

    void selectRowForTest(int row) {
        billTable.setRowSelectionInterval(row, row);
    }

    String statusTextForTest() {
        return status.getText();
    }

    String periodSummaryForTest() {
        return outerSummary.getText();
    }

    String selectionTotalForTest() {
        return selectionTotal.getText();
    }

    String emptyTextForTest() {
        return emptyState.getText();
    }

    int dateRailItemCountForTest() {
        return dateRail.getComponentCount();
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

    private final class EditBillDialog {
        private final JDialog dialog;
        private final AppSnapshot baseSnapshot;
        private final Bill original;
        private final JTextField amount = new JTextField();
        private final JTextField date = new JTextField();
        private final JTextField time = new JTextField();
        private final JTextField purpose = new JTextField();
        private final JComboBox<Category> category = new JComboBox<>();
        private final JComboBox<PaymentMethod> payment = new JComboBox<>();
        private final JTextArea note = new JTextArea(3, 28);
        private final JCheckBox income = new JCheckBox("收入");
        private final JCheckBox expense = new JCheckBox("支出");
        private final JList<Tag> tags = new JList<>();
        private final JLabel error = new JLabel(" ");
        private final JButton save = new JButton("保存修改");
        private boolean submitting;

        private EditBillDialog(Bill bill) {
            original = bill;
            baseSnapshot = Objects.requireNonNull(snapshotSource.get(), "snapshot");
            dialog = new JDialog(SwingUtilities.getWindowAncestor(BillsView.this),
                    "编辑账单", JDialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
            dialog.setSize(620, 620);
            dialog.setLocationRelativeTo(BillsView.this);
            populate();
            dialog.getContentPane().add(form());
            dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowClosing(java.awt.event.WindowEvent event) {
                    closeRequested();
                }
            });
        }

        private void populate() {
            amount.setText(Money.formatCent(original.amountCent()));
            date.setText(original.occurredAt().toLocalDate().toString());
            time.setText(original.timePrecision() == TimePrecision.SECOND
                    ? original.occurredAt().toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                    : "");
            purpose.setText(original.merchantOrPurpose());
            note.setText(original.note());
            income.setSelected(original.type() == BillType.INCOME);
            expense.setSelected(original.type() == BillType.EXPENSE);
            income.addActionListener(event -> typeSelected(BillType.INCOME));
            expense.addActionListener(event -> typeSelected(BillType.EXPENSE));
            for (Category value : baseSnapshot.data().categories().stream()
                    .filter(Category::enabled)
                    .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList()) {
                category.addItem(value);
            }
            category.setSelectedItem(baseSnapshot.categoriesById().get(original.categoryId()));
            payment.addItem(null);
            for (PaymentMethod method : PaymentMethod.values()) {
                payment.addItem(method);
            }
            payment.setSelectedItem(original.paymentMethod());
            tags.setModel(new DefaultListModel<>());
            for (Tag tag : baseSnapshot.data().tags().stream()
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList()) {
                ((DefaultListModel<Tag>) tags.getModel()).addElement(tag);
            }
            tags.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            tags.setVisibleRowCount(5);
            tags.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override public java.awt.Component getListCellRendererComponent(JList<?> list,
                        Object value, int index, boolean selected, boolean focused) {
                    return super.getListCellRendererComponent(list,
                            value instanceof Tag tag ? tag.name() : value, index, selected, focused);
                }
            });
            for (int index = 0; index < tags.getModel().getSize(); index++) {
                if (original.tagIds().contains(tags.getModel().getElementAt(index).id())) {
                    tags.addSelectionInterval(index, index);
                }
            }
            error.setForeground(UiTokens.ERROR);
        }

        private javax.swing.JPanel form() {
            javax.swing.JPanel root = new javax.swing.JPanel(new BorderLayout(0, 12));
            root.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));
            javax.swing.JPanel fields = new javax.swing.JPanel(new GridLayout(0, 2, 10, 8));
            fields.add(new JLabel("类型"));
            javax.swing.JPanel type = new javax.swing.JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            type.add(expense);
            type.add(income);
            fields.add(type);
            fields.add(new JLabel("金额"));
            fields.add(amount);
            fields.add(new JLabel("日期"));
            fields.add(date);
            fields.add(new JLabel("时间"));
            fields.add(time);
            fields.add(new JLabel("用途"));
            fields.add(purpose);
            fields.add(new JLabel("分类"));
            fields.add(category);
            fields.add(new JLabel("标签"));
            fields.add(new JScrollPane(tags));
            fields.add(new JLabel("支付方式"));
            fields.add(payment);
            fields.add(new JLabel("备注"));
            fields.add(new JScrollPane(note));
            root.add(fields, BorderLayout.CENTER);
            javax.swing.JPanel footer = new javax.swing.JPanel(new BorderLayout(8, 0));
            footer.add(error, BorderLayout.CENTER);
            javax.swing.JPanel actions = new javax.swing.JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            JButton cancel = new JButton("取消");
            cancel.addActionListener(event -> closeRequested());
            save.addActionListener(event -> submit());
            actions.add(cancel);
            actions.add(save);
            footer.add(actions, BorderLayout.EAST);
            root.add(footer, BorderLayout.SOUTH);
            return root;
        }

        private void typeSelected(BillType type) {
            expense.setSelected(type == BillType.EXPENSE);
            income.setSelected(type == BillType.INCOME);
            Category selected = (Category) category.getSelectedItem();
            if (selected != null && !selected.scope().supports(type)) {
                category.setSelectedItem(null);
            }
        }

        private void showDialog() {
            dialog.setVisible(true);
        }

        private void closeRequested() {
            if (submitting) {
                return;
            }
            if (isDirty()) {
                int choice = JOptionPane.showOptionDialog(dialog,
                        "当前修改尚未保存。", "放弃修改",
                        JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                        null, new Object[]{"继续编辑", "放弃修改"}, "继续编辑");
                if (choice != 1) {
                    return;
                }
            }
            dialog.dispose();
        }

        private boolean isDirty() {
            return !Money.formatCent(original.amountCent()).equals(amount.getText().trim())
                    || !original.occurredAt().toLocalDate().toString().equals(date.getText().trim())
                    || !original.merchantOrPurpose().equals(purpose.getText().trim())
                    || !original.note().equals(note.getText());
        }

        private void submit() {
            if (submitting) {
                return;
            }
            submitting = true;
            save.setEnabled(false);
            error.setText("正在保存修改……");
            AppSnapshot current = snapshotSource.get();
            if (current == null || billService == null) {
                submitting = false;
                save.setEnabled(true);
                error.setText("账单服务不可用；当前修改已保留。");
                return;
            }
            Bill latest = current.data().bills().stream()
                    .filter(candidate -> candidate.id().equals(original.id())).findFirst().orElse(null);
            if (latest == null) {
                submitting = false;
                save.setEnabled(true);
                error.setText("账单已不存在；请关闭弹层并刷新列表。");
                return;
            }
            List<UUID> selectedTagIds = tags.getSelectedValuesList().stream().map(Tag::id).toList();
            try {
                long amountCent = Money.parseCent(amount.getText().trim());
                LocalDate occurredDate = LocalDate.parse(date.getText().trim());
                String timeText = time.getText().trim();
                LocalTime occurredTime = timeText.isEmpty() ? null : LocalTime.parse(timeText,
                        DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT));
                Category selectedCategory = (Category) category.getSelectedItem();
                if (selectedCategory == null || purpose.getText().isBlank()) {
                    throw new IllegalArgumentException("请填写用途并选择分类。");
                }
                UpdateBillCommand command = new UpdateBillCommand(latest.id(), current.revision(),
                        amountCent, income.isSelected() ? BillType.INCOME : BillType.EXPENSE,
                        occurredDate, occurredTime,
                        occurredTime == null ? TimePrecision.DATE : TimePrecision.SECOND,
                        purpose.getText().trim(), selectedCategory.id(), selectedTagIds,
                        (PaymentMethod) payment.getSelectedItem(), note.getText());
                executor.execute(() -> {
                    Result<CommandSuccess<Bill>> result;
                    try {
                        result = billService.update(command);
                    } catch (RuntimeException exception) {
                        result = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                                "保存服务异常；当前修改已保留。", List.of(), null, null, exception);
                    }
                    Result<CommandSuccess<Bill>> finalResult = result;
                    SwingUtilities.invokeLater(() -> applyEditResult(finalResult));
                });
            } catch (DateTimeParseException | IllegalArgumentException exception) {
                submitting = false;
                save.setEnabled(true);
                error.setText(exception.getMessage());
            }
        }

        private void applyEditResult(Result<CommandSuccess<Bill>> result) {
            submitting = false;
            save.setEnabled(true);
            if (result instanceof Result.Success<CommandSuccess<Bill>> success) {
                dialog.dispose();
                refresh();
                Bill saved = success.value() == null ? null : success.value().value();
                showSavedButNotVisible(saved);
            } else {
                Result.Failure<?> failure = (Result.Failure<?>) result;
                error.setText(failure.message());
                status.setText(failure.message());
            }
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
            dialog = new JDialog(SwingUtilities.getWindowAncestor(BillsView.this),
                    "选择日期范围", JDialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            if (initial != null) {
                draftStart = initial.startInclusive();
                draftEnd = initial.endExclusive().minusDays(1);
                leftYear = draftStart.getYear();
                leftMonth = draftStart.getMonthValue();
            } else {
                LocalDate today = today();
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
            summary.setForeground(UiTokens.TEXT_SECONDARY);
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
            calendars.add(monthPane(leftYear, leftMonth));
            LocalDate right = LocalDate.of(leftYear, leftMonth, 1).plusMonths(1);
            calendars.add(monthPane(right.getYear(), right.getMonthValue()));
            if (reverseReset) {
                summary.setText("请重新选择起点");
                summary.setForeground(UiTokens.WARNING);
            } else if (draftStart == null) {
                summary.setText("已选：全范围（点击应用日期范围生效）");
                summary.setForeground(UiTokens.TEXT_SECONDARY);
            } else if (draftEnd == null) {
                summary.setText("已选：" + draftStart + " → 请选择终点");
                summary.setForeground(UiTokens.BRAND);
            } else {
                summary.setText("已选：" + draftStart + " → " + draftEnd);
                summary.setForeground(UiTokens.TEXT_SECONDARY);
            }
            apply.setEnabled(draftStart == null || draftEnd != null);
            calendars.revalidate();
            calendars.repaint();
        }

        private JPanel monthPane(int year, int month) {
            JPanel pane = new JPanel(new BorderLayout(0, 6));
            JPanel head = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
            JButton prev = new JButton("‹");
            JButton next = new JButton("›");
            JLabel title = new JLabel("%d年%02d月".formatted(year, month));
            prev.addActionListener(event -> moveMonth(-1));
            next.addActionListener(event -> moveMonth(1));
            head.add(prev);
            head.add(title);
            head.add(next);
            pane.add(head, BorderLayout.NORTH);
            JPanel grid = new JPanel(new GridLayout(0, 7, 2, 2));
            for (String weekday : List.of("日", "一", "二", "三", "四", "五", "六")) {
                JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                label.setForeground(UiTokens.TEXT_TERTIARY);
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
                button.setEnabled(!date.isAfter(today()));
                boolean selected = date.equals(draftStart) || date.equals(draftEnd);
                boolean inRange = draftStart != null && draftEnd != null
                        && !date.isBefore(draftStart) && !date.isAfter(draftEnd);
                if (selected) {
                    button.setBackground(UiTokens.BRAND);
                    button.setForeground(Color.WHITE);
                    button.setOpaque(true);
                } else if (inRange) {
                    button.setBackground(UiTokens.BRAND_SOFT);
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

        private void moveMonth(int delta) {
            LocalDate left = LocalDate.of(leftYear, leftMonth, 1).plusMonths(delta);
            leftYear = left.getYear();
            leftMonth = left.getMonthValue();
            repaint();
        }

        private void chooseDay(LocalDate date) {
            if (date.isAfter(today())) {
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
