package com.starflow.ui.bills;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
import javax.swing.JComponent;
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
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.query.BillView;
import com.starflow.application.query.DateGroupView;
import com.starflow.application.query.ImportBatchSummaryView;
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
import com.starflow.ui.component.CategorySelector;
import com.starflow.ui.component.TagInput;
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
    private final QueryService queryService;
    private final StatisticsService statisticsService;
    private final ExecutorService executor;
    private final Consumer<Bill> editAction;
    private final CategorySelector categorySelector = new CategorySelector();
    private final TagInput tagInput = new TagInput();
    private final JPanel categoryChips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JPanel tagChips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JComboBox<ImportBatchChoice> importBatchFilter = new JComboBox<>();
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
    private final JLabel outerSummary = new JLabel("范围汇总：尚未加载。");
    private final JLabel selectionTotal = new JLabel("当前选中范围合计：尚未加载。");
    private final JLabel emptyState = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel("账单页准备就绪。");
    private final JButton editButton = new JButton("编辑");
    private final JButton deleteButton = new JButton("删除");
    private final JButton refreshButton = new JButton("刷新");
    private final JButton clearFiltersButton = new JButton("清除筛选");
    private final JLabel outerRangeLabel = new JLabel("全范围");
    private final JLabel autoGranularityLabel = new JLabel("自动粒度");
    private final JLabel barChartSubtitle = new JLabel("当前周期");
    private final JLabel heatmapSubtitle = new JLabel("每日收支分布");
    private final JLabel periodNavLabel = new JLabel("—");
    private final JButton openRangeButton = new JButton("选择时间范围");
    private final JButton clearRangeButton = new JButton("清空时间范围");
    private final JButton previousPeriodButton = new JButton("‹");
    private final JButton nextPeriodButton = new JButton("›");
    private final JButton autoGranularityButton = new JButton("自动");
    private final JPanel pageContent = com.starflow.ui.component.UIComponents.scrollablePanel(new BorderLayout(0, 14));
    private final JScrollPane pageScroll = new JScrollPane(pageContent);
    private final DateRail dateRail = new DateRail();
    private final JLabel flatModeNotice = new JLabel(" ");
    private final JPanel chipRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JLabel outerIncomeValue = new JLabel("¥0.00");
    private final JLabel outerExpenseValue = new JLabel("¥0.00");
    private final JLabel outerBalanceValue = new JLabel("¥0.00");
    private final OverviewBarChartPanel overviewChart;
    private final AnnualHeatmapPanel heatmap;
    private UiState state = UiState.EMPTY;
    private boolean busy;
    private int updatingFilterControls;
    private Runnable operationFinished = () -> { };
    private List<BillView> visibleBillViews = List.of();
    private List<DateGroupView> visibleDateGroups = List.of();
    private final List<DateRow> dateRows = new java.util.ArrayList<>();
    private LocalDate highlightedDate;
    private Timer highlightTimer;
    private StatisticsView statisticsView;
    private DateRange outerRange;
    private SelectionState selection = SelectionState.none();
    private Set<BillType> typeFilters = Set.of();
    private UUID importBatchId;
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
        this.queryService = Objects.requireNonNull(queryService, "queryService");
        this.statisticsService = Objects.requireNonNull(statisticsService, "statisticsService");
        this.editAction = Objects.requireNonNull(editAction, "editAction");
        this.executor = Objects.requireNonNull(executor, "executor");
        requireEventDispatchThread();
        setBackground(UiTokens.APP_BG);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 14, 20));
        categorySelector.setCreateEnabled(false);
        tagInput.setChanged(this::filtersChanged);
        billTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        billTable.setRowHeight(38);
        billTable.setIntercellSpacing(new Dimension(0, 1));
        billTable.setShowVerticalLines(false);
        billTable.setShowHorizontalLines(true);
        billTable.setGridColor(UiTokens.BORDER);
        billTable.getTableHeader().setReorderingAllowed(false);
        billTable.getTableHeader().setFont(UiTokens.uiFont(12, java.awt.Font.BOLD));
        periodMode.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof ViewMode mode) {
                    setText(switch (mode) {
                        case YEAR -> "按年";
                        case MONTH -> "按月";
                        case WEEK -> "按周";
                    });
                }
                return this;
            }
        });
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
        pageScroll.getViewport().setBackground(UiTokens.APP_BG);
        pageScroll.setBackground(UiTokens.APP_BG);
        pageScroll.getVerticalScrollBar().setUnitIncrement(18);
        pageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pageContent.setOpaque(true);
        pageContent.setBackground(UiTokens.APP_BG);
        pageContent.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 8));
        pageContent.add(header(), BorderLayout.NORTH);
        pageContent.add(body(), BorderLayout.CENTER);
        pageScroll.getVerticalScrollBar().addAdjustmentListener(event -> updateRailIndicator());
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
        selection = pageState.selection();
        refresh();
    }

    /** 导入结果跳转使用：恢复批次筛选和 anchor 后定位到最新发生日。 */
    public void restoreImportedBatch(BillsPageState pageState) {
        requireEventDispatchThread();
        restoreState(pageState);
        if (pageState != null) {
            scrollToDate(pageState.anchorDate());
        }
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
            emptyState.setVisible(statisticsView.list().isEmpty());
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
        outerRangeLabel.setText(rangeLabel(view.effectiveOuterRange()));
        clearRangeButton.setEnabled(view.customOuterRange());
        outerIncomeValue.setText("¥" + Money.formatCent(view.outerSummary().incomeCent()));
        outerExpenseValue.setText("¥" + Money.formatCent(view.outerSummary().expenseCent()));
        outerBalanceValue.setText("¥" + Money.formatCent(view.outerSummary().balanceCent()));
        outerSummary.setText("范围 " + rangeLabel(view.effectiveOuterRange())
                + " ｜ 收入 " + Money.formatCent(view.outerSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.outerSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.outerSummary().balanceCent()));
        selectionTotal.setText("当前选中范围 " + rangeLabel(view.activeListRange())
                + " · 收入 ¥" + Money.formatCent(view.subRangeSummary().incomeCent())
                + " · 支出 ¥" + Money.formatCent(view.subRangeSummary().expenseCent())
                + " · 结余 ¥" + Money.formatCent(view.subRangeSummary().balanceCent()));
    }

    private void clearSummaries() {
        outerIncomeValue.setText("¥0.00");
        outerExpenseValue.setText("¥0.00");
        outerBalanceValue.setText("¥0.00");
        outerSummary.setText(state == UiState.ERROR ? "范围汇总加载失败。" : "范围汇总：暂无数据。");
        selectionTotal.setText(state == UiState.ERROR ? "当前选中范围合计加载失败。"
                : "当前选中范围合计：暂无数据。");
    }

    private void renderRows(StatisticsView view) {
        dateRows.clear();
        if (view.flatMode()) {
            view.list().forEach(this::addBillRow);
        } else {
            for (DateGroupView group : view.dateGroups()) {
                DateRow row = new DateRow(dateRows.size(), group.date(),
                        group.date() + "  " + relativeDay(group.date()) + "  " + group.bills().size() + " 笔");
                dateRows.add(row);
                tableModel.addRow(new Object[]{row.label(), "", "", "", "", "", "", ""});
                group.bills().forEach(this::addBillRow);
            }
        }
        configureDateRowRenderer();
    }

    private void addBillRow(BillView bill) {
        String sign = bill.type() == BillType.INCOME ? "+¥" : "-¥";
        tableModel.addRow(new Object[]{
                occurredAtLabel(bill.occurredAt(), bill.timePrecision()),
                bill.type() == BillType.INCOME ? "收入" : "支出",
                sign + Money.formatCent(bill.amountCent()),
                bill.categoryName(), String.join("、", bill.tagNames()),
                bill.merchantOrPurpose(), paymentLabel(bill.paymentMethod()), bill.note()
        });
    }

    private void configureDateRowRenderer() {
        billTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                JLabel component = (JLabel) super.getTableCellRendererComponent(
                        table, value, selected, focused, row, column);
                boolean header = dateRowAtIndex(row) != null;
                component.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                if (!selected) {
                    component.setBackground(header ? UiTokens.TABLE_HEADER_BG : UiTokens.ELEVATED_BG);
                }
                if (header) {
                    component.setFont(UiTokens.uiFont(12, java.awt.Font.BOLD));
                    component.setForeground(UiTokens.TEXT_PRIMARY);
                    component.setHorizontalAlignment(SwingConstants.LEFT);
                } else {
                    boolean isAmount = column == 2;
                    boolean isType = column == 1;
                    component.setFont(isAmount ? UiTokens.numberFont(13, java.awt.Font.BOLD)
                            : UiTokens.uiFont(13, java.awt.Font.PLAIN));
                    component.setHorizontalAlignment(isAmount ? SwingConstants.RIGHT : SwingConstants.LEFT);
                    String text = value == null ? "" : value.toString();
                    if (isAmount || isType) {
                        boolean isIncome = text.startsWith("+") || "收入".equals(text);
                        component.setForeground(isIncome ? UiTokens.INCOME : UiTokens.EXPENSE);
                    } else if (column == 0 || column == 6 || column == 7) {
                        component.setForeground(UiTokens.TEXT_SECONDARY);
                    } else {
                        component.setForeground(UiTokens.TEXT_PRIMARY);
                    }
                }
                DateRow owner = owningDateRow(row);
                if (owner != null && owner.date().equals(highlightedDate)) {
                    component.setBackground(UiTokens.BRAND_SOFT);
                }
                return component;
            }
        });
    }

    private DateRow dateRowAtIndex(int row) {
        for (DateRow dateRow : dateRows) {
            if (dateRow.row() == row) {
                return dateRow;
            }
        }
        return null;
    }

    private DateRow owningDateRow(int row) {
        DateRow value = null;
        for (DateRow dateRow : dateRows) {
            if (dateRow.row() > row) {
                break;
            }
            value = dateRow;
        }
        return value;
    }

    private BillQuery currentQuery() {
        return new BillQuery(typeFilters, selectedCategoryIds(), selectedTagIds(),
                keywordFilter.getText(), importBatchId);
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
        barChartSubtitle.setText(view.periodWindow().title());
        heatmapSubtitle.setText(view.periodWindow().title() + " · 每日收支分布");
        periodNavLabel.setText(view.periodWindow().navLabel());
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
        button.setFont(UiTokens.uiFont(12, active ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
        button.setBackground(active ? UiTokens.BRAND : UiTokens.ELEVATED_BG);
        button.setForeground(active ? Color.WHITE : UiTokens.TEXT_PRIMARY);
        button.putClientProperty("FlatLaf.style", active
                ? "arc: 9; background: #0071E3; foreground: #FFFFFF; borderColor: #0071E3; hoverBackground: #007AFF"
                : "arc: 9; background: #FFFFFF; foreground: #6E6E73; borderColor: #D1D1D6; hoverBackground: #F4F5F7");
    }

    private void renderDateRail(StatisticsView view) {
        flatModeNotice.setText(view.flatMode() ? "按金额排序时不按日期分组" : " ");
        if (view.flatMode()) {
            dateRail.render(List.of(), null);
            return;
        }
        dateRail.render(view.dateGroups().stream()
                .map(group -> new DateRail.Entry(group.date(), group.bills().size(), group.expenseCent()))
                .toList(), highlightedDate);
        updateRailIndicator();
    }

    private void scrollToDate(LocalDate date) {
        if (visibleDateGroups.isEmpty()) {
            return;
        }
        highlightedDate = date;
        int cursor = 0;
        for (DateGroupView group : visibleDateGroups) {
            if (group.date().equals(date)) {
                java.awt.Rectangle rect = billTable.getCellRect(cursor, 0, true);
                java.awt.Point point = SwingUtilities.convertPoint(billTable, rect.x, rect.y, pageContent);
                pageScroll.getVerticalScrollBar().setValue(Math.max(0, point.y));
                break;
            }
            cursor += 1 + group.bills().size();
        }
        renderDateRail(statisticsView);
        startHighlightTimer(() -> {
            highlightedDate = null;
            billTable.repaint();
            if (statisticsView != null) {
                renderDateRail(statisticsView);
            }
        });
        billTable.repaint();
        status.setText("已定位到 " + date + "。");
    }

    private void updateRailIndicator() {
        if (dateRows.isEmpty()) {
            return;
        }
        int viewportTop = pageScroll.getVerticalScrollBar().getValue();
        LocalDate nearest = null;
        for (DateRow row : dateRows) {
            java.awt.Rectangle bounds = billTable.getCellRect(row.row(), 0, true);
            int y = SwingUtilities.convertPoint(billTable, bounds.x, bounds.y, pageContent).y;
            if (y <= viewportTop + 80) {
                nearest = row.date();
            } else {
                break;
            }
        }
        if (nearest != null) {
            dateRail.setCurrent(nearest);
        }
    }

    private void startHighlightTimer(Runnable onFinished) {
        if (highlightTimer != null) {
            highlightTimer.stop();
        }
        highlightTimer = new Timer(2000, event -> {
            onFinished.run();
            highlightTimer = null;
        });
        highlightTimer.setRepeats(false);
        highlightTimer.start();
    }

    private void clearDateHighlight() {
        highlightedDate = null;
        if (highlightTimer != null) {
            highlightTimer.stop();
            highlightTimer = null;
        }
        dateRail.clearCurrent();
    }

    private void restoreWorkingState(BillsPageState pageState) {
        outerRange = pageState.outerRange();
        selection = pageState.selection();
        anchorDate.setText(pageState.anchorDate().toString());
        periodMode.setSelectedItem(pageState.granularityOverride());
        typeFilters = Set.copyOf(pageState.query().types());
        importBatchId = pageState.query().importBatchId();
        categorySelector.setSelected(pageState.query().categoryIds().stream().findFirst().orElse(null));
        tagInput.setSelectedIds(List.copyOf(pageState.query().tagIds()));
        keywordFilter.setText(pageState.query().keyword());
        refreshFilterOptions();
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
        categorySelector.setEnabled(enabled);
        tagInput.setEnabled(enabled);
        categoryChips.setEnabled(enabled);
        tagChips.setEnabled(enabled);
        importBatchFilter.setEnabled(enabled);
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
        if (paymentMethod == null) {
            return "";
        }
        return switch (paymentMethod) {
            case WECHAT -> "微信";
            case ALIPAY -> "支付宝";
            case BANK_CARD -> "银行卡";
            case CASH -> "现金";
            case OTHER -> "其他";
        };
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
        updatingFilterControls++;
        try {
            typeFilters = Set.of();
            categorySelector.setSelected(null);
            tagInput.setSelectedIds(List.of());
            keywordFilter.setText("");
            importBatchId = null;
            selectImportBatch(null);
            sortOption.setSelectedItem(SortOption.OCCURRED_DESC);
        } finally {
            updatingFilterControls--;
        }
        renderFilterChips(snapshotSource.get());
        billTable.clearSelection();
        clearDateHighlight();
        refresh();
        status.setText("已清除公共筛选；外层时间范围保持不变。");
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
        billTable.clearSelection();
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
        billTable.clearSelection();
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
                : snapshot.data().categories().stream().filter(Category::enabled)
                        .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList();
        categorySelector.setData(availableCategories, categoryUsage(snapshot));
        categorySelector.setBillType(typeFilters.size() == 1 ? typeFilters.iterator().next() : BillType.EXPENSE);
        List<Tag> availableTags = snapshot == null ? List.of()
                : snapshot.data().tags().stream().filter(Tag::enabled)
                        .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList();
        tagInput.setTags(availableTags);
        renderFilterChips(snapshot);
        refreshImportBatchOptions(snapshot);
    }

    private Set<UUID> selectedCategoryIds() {
        return categorySelector.selectedId() == null ? Set.of() : Set.of(categorySelector.selectedId());
    }

    private Set<UUID> selectedTagIds() {
        return new LinkedHashSet<>(tagInput.selectedIds());
    }

    private void selectCategories(Set<UUID> ids) {
        categorySelector.setSelected(ids.isEmpty() ? null : ids.iterator().next());
    }

    private void selectTags(Set<UUID> ids) {
        tagInput.setSelectedIds(List.copyOf(ids));
    }

    private java.util.Map<UUID, Integer> categoryUsage(AppSnapshot snapshot) {
        if (snapshot == null) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, Integer> counts = new java.util.HashMap<>();
        for (Bill bill : snapshot.data().bills()) {
            counts.merge(bill.categoryId(), 1, Integer::sum);
        }
        return counts;
    }

    private void renderFilterChips(AppSnapshot snapshot) {
        categoryChips.removeAll();
        tagChips.removeAll();
        if (snapshot == null) {
            return;
        }
        for (UUID id : selectedCategoryIds()) {
            Category category = snapshot.categoriesById().get(id);
            if (category != null) {
                categoryChips.add(chip(category.name(), () -> {
                    categorySelector.setSelected(null);
                    filtersChanged();
                }));
            }
        }
        for (UUID id : selectedTagIds()) {
            Tag tag = snapshot.tagsById().get(id);
            if (tag != null) {
                tagChips.add(chip(tag.name(), () -> {
                    List<UUID> remaining = new java.util.ArrayList<>(tagInput.selectedIds());
                    remaining.remove(id);
                    tagInput.setSelectedIds(remaining);
                    filtersChanged();
                }));
            }
        }
        categoryChips.revalidate();
        categoryChips.repaint();
        tagChips.revalidate();
        tagChips.repaint();
        chipRow.setVisible(categoryChips.getComponentCount() > 0 || tagChips.getComponentCount() > 0);
    }

    private JButton chip(String text, Runnable remove) {
        JButton chip = new JButton(text + " ×");
        chip.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        chip.setMargin(new java.awt.Insets(2, 8, 2, 8));
        chip.putClientProperty("FlatLaf.style",
                "arc: 999; background: #EAF3FF; foreground: #0071E3; borderColor: #B8D8FF; hoverBackground: #FFE5E3; hoverForeground: #D92D20");
        chip.addActionListener(event -> remove.run());
        return chip;
    }

    private void refreshImportBatchOptions(AppSnapshot snapshot) {
        UUID previous = importBatchId;
        updatingFilterControls++;
        try {
            importBatchFilter.removeAllItems();
            importBatchFilter.addItem(ImportBatchChoice.all());
            if (snapshot != null) {
                for (ImportBatchSummaryView batch : queryService.listImportBatches(snapshot)) {
                    importBatchFilter.addItem(new ImportBatchChoice(batch.batchId(),
                            batch.fileName() + " · " + batch.acceptedRows() + " 笔"));
                }
            }
            selectImportBatch(previous);
        } finally {
            updatingFilterControls--;
        }
    }

    private void selectImportBatch(UUID batchId) {
        importBatchId = batchId;
        for (int index = 0; index < importBatchFilter.getItemCount(); index++) {
            ImportBatchChoice choice = importBatchFilter.getItemAt(index);
            if (Objects.equals(choice.batchId(), batchId)) {
                importBatchFilter.setSelectedIndex(index);
                return;
            }
        }
        importBatchFilter.setSelectedIndex(0);
        importBatchId = null;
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
        categorySelector.setSelectionChanged((id, name) -> {
            renderFilterChips(snapshotSource.get());
            filtersChanged();
        });
        importBatchFilter.addActionListener(event -> {
            if (updatingFilterControls == 0 && importBatchFilter.getSelectedItem() instanceof ImportBatchChoice choice) {
                importBatchId = choice.batchId();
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
        JPanel outer = new JPanel(new BorderLayout(0, 14));
        outer.setOpaque(false);
        JPanel titleRow = new JPanel(new BorderLayout(12, 0));
        titleRow.setOpaque(false);
        titleRow.add(com.starflow.ui.component.UIComponents.pageHeader("账单详细",
                "查看收支趋势、筛选账单并恢复上次的浏览上下文。"), BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(refreshButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(editButton);
        com.starflow.ui.component.UIComponents.styleDangerButton(deleteButton);
        actions.add(refreshButton);
        actions.add(editButton);
        actions.add(deleteButton);
        titleRow.add(actions, BorderLayout.EAST);
        outer.add(titleRow, BorderLayout.NORTH);

        JPanel rangeCard = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 10));
        JPanel rangeRow = new JPanel(new BorderLayout(10, 0));
        rangeRow.setOpaque(false);
        JPanel rangeLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        rangeLeft.setOpaque(false);
        JLabel rangeTitle = com.starflow.ui.component.UIComponents.fieldLabel("时间范围");
        com.starflow.ui.component.UIComponents.styleSecondaryButton(openRangeButton);
        com.starflow.ui.component.UIComponents.styleGhostButton(clearRangeButton);
        outerRangeLabel.setFont(UiTokens.numberFont(13, java.awt.Font.BOLD));
        outerRangeLabel.setForeground(UiTokens.BRAND);
        JPanel rangePill = com.starflow.ui.component.UIComponents.roundedBox(
                new FlowLayout(FlowLayout.LEFT, 0, 0), 999,
                UiTokens.BRAND_SUBTLE, UiTokens.BRAND_BORDER, false, new java.awt.Insets(4, 12, 4, 12));
        rangePill.add(outerRangeLabel);
        rangeLeft.add(rangeTitle);
        rangeLeft.add(rangePill);
        rangeLeft.add(openRangeButton);
        rangeLeft.add(clearRangeButton);
        rangeRow.add(rangeLeft, BorderLayout.WEST);
        rangeCard.add(rangeRow, BorderLayout.NORTH);

        JPanel summaryRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 28, 0));
        summaryRow.setOpaque(false);
        summaryRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        summaryRow.add(summaryMetric("收入", outerIncomeValue, UiTokens.INCOME));
        summaryRow.add(summaryMetric("支出", outerExpenseValue, UiTokens.EXPENSE));
        summaryRow.add(summaryMetric("结余", outerBalanceValue, UiTokens.TEXT_PRIMARY));
        rangeCard.add(summaryRow, BorderLayout.CENTER);
        outer.add(rangeCard, BorderLayout.CENTER);
        return outer;
    }

    private static JPanel summaryMetric(String label, JLabel valueLabel, Color valueColor) {
        JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        item.setOpaque(false);
        JLabel title = com.starflow.ui.component.UIComponents.secondary(label);
        valueLabel.setFont(UiTokens.numberFont(19, java.awt.Font.BOLD));
        valueLabel.setForeground(valueColor);
        item.add(title);
        item.add(valueLabel);
        return item;
    }

    private JPanel body() {
        overviewChart.setPreferredSize(new Dimension(320, 200));
        overviewChart.setMinimumSize(new Dimension(240, 190));
        heatmap.setPreferredSize(new Dimension(320, 200));
        heatmap.setMinimumSize(new Dimension(240, 190));

        JPanel charts = new JPanel(new GridLayout(1, 2, 14, 0));
        charts.setOpaque(false);
        charts.add(chartCard("总览柱状图", barChartSubtitle, overviewChart, true));
        charts.add(chartCard("每日消费热力点阵", heatmapSubtitle, heatmap, false));
        charts.setPreferredSize(new Dimension(0, 300));
        charts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 310));

        JPanel filterCard = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 12));
        JPanel filterHeader = new JPanel(new BorderLayout());
        filterHeader.setOpaque(false);
        filterHeader.add(com.starflow.ui.component.UIComponents.sectionTitle("筛选与排序"),
                BorderLayout.WEST);
        com.starflow.ui.component.UIComponents.styleGhostButton(clearFiltersButton);
        filterHeader.add(clearFiltersButton, BorderLayout.EAST);
        filterCard.add(filterHeader, BorderLayout.NORTH);

        JPanel filterGrid = new JPanel(new java.awt.GridBagLayout());
        filterGrid.setOpaque(false);
        periodMode.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));
        anchorDate.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));
        importBatchFilter.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));
        keywordFilter.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));
        keywordFilter.putClientProperty("JTextField.placeholderText", "用途、备注、分类或标签…");
        sortOption.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));

        addFilterCell(filterGrid, 0, 0, labeled("粒度", periodMode));
        addFilterCell(filterGrid, 1, 0, labeled("锚点日期", anchorDate));
        addFilterCell(filterGrid, 2, 0, labeled("类型", typeButtons()));
        addFilterCell(filterGrid, 3, 0, labeled("导入批次", importBatchFilter));
        addFilterCell(filterGrid, 0, 1, labeled("分类", categorySelector));
        addFilterCell(filterGrid, 1, 1, labeled("标签", tagInput));
        addFilterCell(filterGrid, 2, 1, labeled("关键词", keywordFilter));
        addFilterCell(filterGrid, 3, 1, labeled("排序", sortOption));
        filterCard.add(filterGrid, BorderLayout.CENTER);

        chipRow.removeAll();
        chipRow.setOpaque(false);
        chipRow.add(com.starflow.ui.component.UIComponents.tertiary("已选筛选："));
        categoryChips.setOpaque(false);
        tagChips.setOpaque(false);
        chipRow.add(categoryChips);
        chipRow.add(tagChips);
        chipRow.setVisible(false);
        filterCard.add(chipRow, BorderLayout.SOUTH);

        JPanel listPanel = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 10));
        JPanel listHeader = new JPanel(new BorderLayout(10, 0));
        listHeader.setOpaque(false);
        JPanel listTitleWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        listTitleWrap.setOpaque(false);
        listTitleWrap.add(com.starflow.ui.component.UIComponents.sectionTitle("账单明细"));
        flatModeNotice.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        flatModeNotice.setForeground(UiTokens.BRAND);
        listTitleWrap.add(flatModeNotice);
        listHeader.add(listTitleWrap, BorderLayout.WEST);
        selectionTotal.setFont(UiTokens.numberFont(12, java.awt.Font.PLAIN));
        selectionTotal.setForeground(UiTokens.TEXT_SECONDARY);
        listHeader.add(selectionTotal, BorderLayout.EAST);
        listPanel.add(listHeader, BorderLayout.NORTH);

        JPanel tableContainer = new JPanel(new BorderLayout());
        tableContainer.setOpaque(true);
        tableContainer.setBackground(UiTokens.ELEVATED_BG);
        tableContainer.setBorder(BorderFactory.createLineBorder(UiTokens.BORDER));
        tableContainer.add(billTable.getTableHeader(), BorderLayout.NORTH);
        billTable.setFillsViewportHeight(false);
        tableContainer.add(billTable, BorderLayout.CENTER);
        listPanel.add(tableContainer, BorderLayout.CENTER);

        emptyState.setFont(UiTokens.uiFont(14, java.awt.Font.PLAIN));
        emptyState.setForeground(UiTokens.TEXT_SECONDARY);
        emptyState.setBorder(BorderFactory.createEmptyBorder(32, 16, 32, 16));
        listPanel.add(emptyState, BorderLayout.SOUTH);

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        charts.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        filterCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        listPanel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        content.add(charts);
        content.add(Box.createVerticalStrut(14));
        content.add(filterCard);
        content.add(Box.createVerticalStrut(14));
        content.add(listPanel);
        listPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        dateRail.setPreferredSize(new Dimension(34, 0));
        JPanel page = new JPanel(new BorderLayout(8, 0));
        page.setOpaque(false);
        page.add(content, BorderLayout.CENTER);
        page.add(dateRail, BorderLayout.EAST);
        return page;
    }

    private static void addFilterCell(JPanel grid, int x, int y, JComponent cell) {
        java.awt.GridBagConstraints gbc = new java.awt.GridBagConstraints();
        gbc.gridx = x;
        gbc.gridy = y;
        gbc.weightx = 1.0;
        gbc.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gbc.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gbc.insets = new java.awt.Insets(4, 5, 4, 5);
        grid.add(cell, gbc);
    }

    private static JPanel labeled(String label, java.awt.Component component) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.add(com.starflow.ui.component.UIComponents.secondary(label), BorderLayout.NORTH);
        panel.add(component, BorderLayout.CENTER);
        return panel;
    }

    private JPanel typeButtons() {
        JPanel panel = new JPanel(new GridLayout(1, 3, 4, 0));
        panel.setOpaque(false);
        panel.setPreferredSize(new Dimension(120, UiTokens.CONTROL_HEIGHT));
        panel.add(totalTypeButton);
        panel.add(incomeTypeButton);
        panel.add(expenseTypeButton);
        return panel;
    }

    private JPanel chartCard(String title, JLabel subtitle, JPanel chart, boolean bar) {
        JPanel card = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 8));
        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        JLabel heading = com.starflow.ui.component.UIComponents.sectionTitle(title);
        subtitle.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        subtitle.setForeground(UiTokens.TEXT_TERTIARY);
        text.add(heading);
        text.add(subtitle);
        head.add(text, BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        controls.setOpaque(false);
        if (bar) {
            autoGranularityLabel.setFont(UiTokens.uiFont(11, java.awt.Font.BOLD));
            autoGranularityLabel.setForeground(UiTokens.BRAND);
            com.starflow.ui.component.UIComponents.styleSoftButton(autoGranularityButton);
            autoGranularityButton.setFont(UiTokens.uiFont(11, java.awt.Font.BOLD));
            autoGranularityButton.setMargin(new java.awt.Insets(3, 10, 3, 10));
            controls.add(autoGranularityLabel);
            controls.add(autoGranularityButton);
        } else {
            JLabel syncNote = com.starflow.ui.component.UIComponents.tertiary("收 / 支 / 总与公共筛选同步");
            controls.add(syncNote);
        }
        head.add(controls, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);
        card.add(chart, BorderLayout.CENTER);

        if (bar) {
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
            footer.setOpaque(false);
            footer.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(8, 0, 0, 0)));
            com.starflow.ui.component.UIComponents.styleGhostButton(previousPeriodButton);
            com.starflow.ui.component.UIComponents.styleGhostButton(nextPeriodButton);
            previousPeriodButton.setMargin(new java.awt.Insets(0, 0, 0, 0));
            nextPeriodButton.setMargin(new java.awt.Insets(0, 0, 0, 0));
            previousPeriodButton.setFont(UiTokens.uiFont(16, java.awt.Font.BOLD));
            nextPeriodButton.setFont(UiTokens.uiFont(16, java.awt.Font.BOLD));
            previousPeriodButton.setPreferredSize(new Dimension(32, 28));
            nextPeriodButton.setPreferredSize(new Dimension(32, 28));
            periodNavLabel.setFont(UiTokens.numberFont(13, java.awt.Font.BOLD));
            periodNavLabel.setForeground(UiTokens.TEXT_PRIMARY);
            footer.add(previousPeriodButton);
            footer.add(periodNavLabel);
            footer.add(nextPeriodButton);
            card.add(footer, BorderLayout.SOUTH);
        } else {
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            footer.setOpaque(false);
            footer.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(8, 0, 0, 0)));
            footer.add(com.starflow.ui.component.UIComponents.tertiary("点击日期格子可定位当日账单"));
            card.add(footer, BorderLayout.SOUTH);
        }
        return card;
    }

    private JPanel statusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));
        status.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        status.setForeground(UiTokens.TEXT_TERTIARY);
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

    int selectedRowForTest() {
        return billTable.getSelectedRow();
    }

    int selectedCategoryCountForTest() {
        return selectedCategoryIds().size();
    }

    int selectedTagCountForTest() {
        return selectedTagIds().size();
    }

    void selectCategoryForTest(UUID categoryId) {
        categorySelector.setSelected(categoryId);
        filtersChanged();
    }

    void selectTagsForTest(List<UUID> tagIds) {
        tagInput.setSelectedIds(tagIds);
        filtersChanged();
    }

    void selectTypeForTest(BillType type) {
        typeFilters = type == null ? Set.of() : Set.of(type);
        refresh();
    }

    void setSortForTest(BillSortKey sortKey) {
        sortOption.setSelectedItem(SortOption.from(sortKey));
        filtersChanged();
    }

    void scrollToDateForTest(LocalDate date) {
        scrollToDate(date);
    }

    boolean importBatchFilterVisibleForTest() {
        return importBatchFilter.getParent() != null;
    }

    int importBatchOptionCountForTest() {
        return importBatchFilter.getItemCount();
    }

    void selectImportBatchForTest(UUID batchId) {
        selectImportBatch(batchId);
        filtersChanged();
    }

    List<String> groupHeadersForTest() {
        List<String> headers = new java.util.ArrayList<>();
        for (int row = 0; row < tableModel.getRowCount(); row++) {
            Object value = tableModel.getValueAt(row, 0);
            if (value instanceof String text && text.contains("笔")) {
                headers.add(text);
            }
        }
        return headers;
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

    String flatModeTextForTest() {
        return flatModeNotice.getText();
    }

    String periodNavigationForTest() {
        return periodNavLabel.getText();
    }

    void setKeywordForTest(String keyword) {
        keywordFilter.setText(keyword);
        filtersChanged();
    }

    int dateRailItemCountForTest() {
        return dateRail.entries.size();
    }

    private record DateRow(int row, LocalDate date, String label) {
    }

    private record ImportBatchChoice(UUID batchId, String label) {
        private static ImportBatchChoice all() {
            return new ImportBatchChoice(null, "全部批次");
        }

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
        private final com.starflow.ui.component.CategorySelector category = new com.starflow.ui.component.CategorySelector();
        private final com.starflow.ui.component.TagInput tags = new com.starflow.ui.component.TagInput();
        private final JComboBox<PaymentMethod> payment = new JComboBox<>();
        private final JTextArea note = new JTextArea(3, 28);
        private final JCheckBox income = new JCheckBox("??");
        private final JCheckBox expense = new JCheckBox("??");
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
            List<Category> categories = baseSnapshot.data().categories().stream()
                    .filter(Category::enabled)
                    .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList();
            category.setData(categories, java.util.Map.of());
            category.setBillType(original.type());
            category.setSelected(original.categoryId());
            category.setCreateEnabled(false);
            List<Tag> allTags = baseSnapshot.data().tags().stream().filter(Tag::enabled)
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList();
            tags.setTags(allTags);
            tags.setSelectedIds(original.tagIds());
            payment.addItem(null);
            for (PaymentMethod method : PaymentMethod.values()) {
                payment.addItem(method);
            }
            payment.setSelectedItem(original.paymentMethod());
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
            fields.add(tags);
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
            category.setBillType(type);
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
                    || !original.note().equals(note.getText())
                    || !Objects.equals(original.categoryId(), category.selectedId())
                    || !Objects.equals(original.paymentMethod(), payment.getSelectedItem())
                    || !Objects.equals(original.tagIds(), tags.selectedIds())
                    || (original.type() == BillType.INCOME) != income.isSelected()
                    || (original.timePrecision() == TimePrecision.SECOND
                        && !original.occurredAt().toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                                .equals(time.getText().trim()));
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
            List<UUID> selectedTagIds = tags.selectedIds();
            try {
                long amountCent = Money.parseCent(amount.getText().trim());
                LocalDate occurredDate = LocalDate.parse(date.getText().trim());
                String timeText = time.getText().trim();
                LocalTime occurredTime = timeText.isEmpty() ? null : LocalTime.parse(timeText,
                        DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT));
                UUID selectedCategoryId = category.selectedId();
                if (selectedCategoryId == null || purpose.getText().isBlank()) {
                    throw new IllegalArgumentException("请填写用途并选择分类。");
                }
                UpdateBillCommand command = new UpdateBillCommand(latest.id(), current.revision(),
                        amountCent, income.isSelected() ? BillType.INCOME : BillType.EXPENSE,
                        occurredDate, occurredTime,
                        occurredTime == null ? TimePrecision.DATE : TimePrecision.SECOND,
                        purpose.getText().trim(), selectedCategoryId, selectedTagIds,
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
            JButton prev = new JButton("?");
            JButton next = new JButton("?");
            JTextField title = new JTextField("%d?%02d?".formatted(year, month), 8);
            title.setHorizontalAlignment(SwingConstants.CENTER);
            title.setEditable(true);
            prev.addActionListener(event -> moveMonth(year, month, -1));
            next.addActionListener(event -> moveMonth(year, month, 1));
            title.addActionListener(event -> parseMonthTitle(title.getText(), year, month));
            head.add(prev);
            head.add(title);
            head.add(next);
            pane.add(head, BorderLayout.NORTH);
            JPanel grid = new JPanel(new GridLayout(0, 7, 2, 2));
            for (String weekday : List.of("?", "?", "?", "?", "?", "?", "?")) {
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
            pane.setPreferredSize(new Dimension(330, 250));
            return pane;
        }

        private void parseMonthTitle(String text, int currentYear, int currentMonth) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("\\s*(\\d{4})\\s*?\\s*(\\d{1,2})\\s*?\\s*").matcher(text);
            if (!matcher.matches()) {
                status.setText("年月格式无效；请输入例如 2026年11月。");
                repaint();
                return;
            }
            int year = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            if (month < 1 || month > 12) {
                status.setText("月份必须在 1 到 12 之间。");
                repaint();
                return;
            }
            if (currentYear == leftYear && currentMonth == leftMonth) {
                leftYear = year;
                leftMonth = month;
            } else {
                LocalDate right = LocalDate.of(year, month, 1).minusMonths(1);
                leftYear = right.getYear();
                leftMonth = right.getMonthValue();
            }
            repaint();
        }

        private void moveMonth(int year, int month, int delta) {
            LocalDate candidate = LocalDate.of(year, month, 1).plusMonths(delta);
            if (year == leftYear && month == leftMonth) {
                leftYear = candidate.getYear();
                leftMonth = candidate.getMonthValue();
            } else {
                LocalDate left = candidate.minusMonths(1);
                leftYear = left.getYear();
                leftMonth = left.getMonthValue();
            }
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
            } else if (date.isBefore(draftStart) || date.isAfter(draftEnd)) {
                draftStart = date;
                draftEnd = null;
            } else {
                draftStart = null;
                draftEnd = null;
            }
            repaint();
        }
    }

    private final class DateRail extends JComponent {
        private static final int WIDTH = 40;
        private static final int TOP = 12;
        private static final int ROW_STEP = 13;
        private final List<Entry> entries = new java.util.ArrayList<>();
        private LocalDate current;
        private LocalDate target;
        private int hovered = -1;
        private String popupText;

        private DateRail() {
            setOpaque(false);
            setPreferredSize(new Dimension(WIDTH, 0));
            setMinimumSize(new Dimension(WIDTH, 0));
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    int next = indexAt(event.getY());
                    if (next != hovered) {
                        hovered = next;
                        Entry entry = next < 0 ? null : entries.get(next);
                        popupText = entry == null ? null : entry.date() + " ? " + entry.count()
                                + " 笔 ? 支出 " + Money.formatCent(entry.expenseCent());
                        setToolTipText(popupText);
                        repaint();
                    }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent event) {
                    hovered = -1;
                    popupText = null;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent event) {
                    int index = indexAt(event.getY());
                    if (index >= 0) {
                        scrollToDate(entries.get(index).date());
                    }
                }
            });
        }

        private void render(List<Entry> nextEntries, LocalDate highlighted) {
            entries.clear();
            entries.addAll(List.copyOf(nextEntries));
            target = highlighted;
            if (current != null && entries.stream().noneMatch(entry -> entry.date().equals(current))) {
                current = null;
            }
            setPreferredSize(new Dimension(WIDTH, Math.max(1, TOP * 2 + entries.size() * ROW_STEP)));
            revalidate();
            repaint();
        }

        private void setCurrent(LocalDate date) {
            if (!Objects.equals(current, date)) {
                current = date;
                repaint();
            }
        }

        private void clearCurrent() {
            current = null;
            target = null;
            repaint();
        }

        private int indexAt(int y) {
            int index = (y - TOP) / ROW_STEP;
            return index >= 0 && index < entries.size() ? index : -1;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (entries.isEmpty()) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int index = 0; index < entries.size(); index++) {
                    Entry entry = entries.get(index);
                    int y = TOP + index * ROW_STEP;
                    boolean active = entry.date().equals(current) || entry.date().equals(target);
                    int distance = hovered < 0 ? Integer.MAX_VALUE : Math.abs(index - hovered);
                    int length = active ? 22 : distance == 0 ? 20 : distance == 1 ? 14 : 10;
                    int alpha = active || distance == 0 ? 255 : distance == 1 ? 170 : 90;
                    g.setColor(active ? UiTokens.BRAND : new Color(0, 113, 227, alpha));
                    int x = getWidth() - length - 2;
                    g.setStroke(new java.awt.BasicStroke(active ? 2.4f : 1.2f,
                            java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g.drawLine(x, y, getWidth() - 2, y);
                    if (index < entries.size() - 1
                            && entries.get(index + 1).date().getMonthValue() != entry.date().getMonthValue()) {
                        g.setColor(new Color(0xE5E5EA));
                        g.fillRoundRect(getWidth() - 7, y + 5, 5, 1, 1, 1);
                    }
                }
            } finally {
                g.dispose();
            }
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            return popupText;
        }

        private record Entry(LocalDate date, int count, long expenseCent) {
        }
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("账单页必须在 EDT 上创建和更新。");
        }
    }
}
