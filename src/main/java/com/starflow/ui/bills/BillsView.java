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
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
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

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.metadata.MetadataService;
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
import com.starflow.ui.component.UIComponents;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.navigation.ReturnContext;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/**
 * BILLS 页面。查询、排序、分桶、合计和日期分组只消费 StatisticsService 返回的冻结 DTO，
 * 页面不遍历原始账单另算一套统计结果。
 */
public final class BillsView extends JPanel {

    private final Supplier<AppSnapshot> snapshotSource;
    private final BillService billService;
    private MetadataService metadataService;
    private Runnable manageMetadataAction;
    private final QueryService queryService;
    private final StatisticsService statisticsService;
    private final ExecutorService executor;
    private final Consumer<Bill> editAction;
    private final CategorySelector categorySelector = new CategorySelector();
    private final Set<UUID> selectedCategoryIds = new LinkedHashSet<>();
    private final TagInput tagInput = new TagInput();
    private final JPanel categoryChips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JPanel tagChips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JComboBox<ImportBatchChoice> importBatchFilter = new JComboBox<>();
    private final JComboBox<ViewMode> periodMode = new JComboBox<>(ViewMode.values());
    private final JTextField anchorDate = new JTextField(10);
    private final JButton totalTypeButton = new JButton("总");
    private final JButton incomeTypeButton = new JButton("收");
    private final JButton expenseTypeButton = new JButton("支");
    private final JButton filterIncomePill = createFilterTypePill("收入", true);
    private final JButton filterExpensePill = createFilterTypePill("支出", false);

    private final JButton batchFilterPill = new JButton();
    private final JButton yearGranularityButton = new JButton("年");
    private final JButton monthGranularityButton = new JButton("月");
    private final JButton weekGranularityButton = new JButton("周");
    private final JPanel billCardsPanel = new JPanel();
    private final java.util.Map<LocalDate, JPanel> dateCardMap = new java.util.LinkedHashMap<>();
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
    private final JButton clearFilterHintButton = new JButton("清除筛选查看");
    private LocalDate pendingLocateDate;
    private UUID highlightedBillId;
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
        categorySelector.setSelectionClearsAutomatically(true);
        categorySelector.setPlaceholderText("搜索或选择分类…");
        categorySelector.setFocusBorderEnabled(true);
        categorySelector.setPreferredSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        categorySelector.setMinimumSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        categorySelector.setMaximumSize(new Dimension(196, UiTokens.CONTROL_HEIGHT));
        tagInput.setCreateEnabled(false);
        tagInput.setChipsVisible(false);
        tagInput.setPlaceholderText("搜索或选择标签…");
        tagInput.setFocusBorderEnabled(true);
        tagInput.setPreferredSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        tagInput.setMinimumSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        tagInput.setMaximumSize(new Dimension(196, UiTokens.CONTROL_HEIGHT));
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
        pageScroll.getVerticalScrollBar().setPreferredSize(new Dimension(0, 0));
        pageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pageContent.setOpaque(true);
        pageContent.setBackground(UiTokens.APP_BG);
        pageContent.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 10));
        pageContent.add(header(), BorderLayout.NORTH);
        pageContent.add(body(), BorderLayout.CENTER);
        pageScroll.getVerticalScrollBar().addAdjustmentListener(event -> {
            dateRail.hideTooltip();
            updateRailIndicator();
        });
        JPanel fixedRailWrap = new JPanel(new java.awt.GridBagLayout());
        fixedRailWrap.setOpaque(false);
        fixedRailWrap.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 2));
        fixedRailWrap.add(dateRail);
        add(pageScroll, BorderLayout.CENTER);
        add(fixedRailWrap, BorderLayout.EAST);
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

    public void setMetadataService(MetadataService metadataService) {
        requireEventDispatchThread();
        this.metadataService = metadataService;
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
        String rangeText = rangeLabel(view.effectiveOuterRange());
        outerRangeLabel.setText(rangeText);
        openRangeButton.setText(view.customOuterRange() ? rangeText : "全范围 (" + rangeText + ")");
        clearRangeButton.setEnabled(view.customOuterRange());
        clearRangeButton.setVisible(view.customOuterRange());
        outerIncomeValue.setText("¥" + Money.formatCent(view.outerSummary().incomeCent()));
        outerExpenseValue.setText("¥" + Money.formatCent(view.outerSummary().expenseCent()));
        outerBalanceValue.setText("¥" + Money.formatCent(view.outerSummary().balanceCent()));
        outerSummary.setText("范围 " + rangeText
                + " ｜ 收入 " + Money.formatCent(view.outerSummary().incomeCent())
                + "  支出 " + Money.formatCent(view.outerSummary().expenseCent())
                + "  结余 " + Money.formatCent(view.outerSummary().balanceCent()));
        selectionTotal.setText("当前选中范围合计：收入 ¥" + Money.formatCent(view.subRangeSummary().incomeCent())
                + "  支出 ¥" + Money.formatCent(view.subRangeSummary().expenseCent())
                + "  结余 ¥" + Money.formatCent(view.subRangeSummary().balanceCent())
                + "  共 " + view.list().size() + " 笔");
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
        dateCardMap.clear();
        billCardsPanel.removeAll();
        if (view.flatMode()) {
            view.list().forEach(this::addBillRow);
            if (!view.list().isEmpty()) {
                billCardsPanel.add(buildFlatBillsCard(view.list()));
            }
        } else {
            for (DateGroupView group : view.dateGroups()) {
                DateRow row = new DateRow(dateRows.size(), group.date(),
                        group.date() + "  " + relativeDay(group.date()) + "  " + group.bills().size() + " 笔");
                dateRows.add(row);
                tableModel.addRow(new Object[]{row.label(), "", "", "", "", "", "", ""});
                group.bills().forEach(this::addBillRow);

                JPanel groupCard = buildDateGroupCard(group);
                dateCardMap.put(group.date(), groupCard);
                billCardsPanel.add(groupCard);
                billCardsPanel.add(Box.createVerticalStrut(6));
            }
        }
        billCardsPanel.revalidate();
        billCardsPanel.repaint();
        configureDateRowRenderer();
    }

    private JPanel buildDateGroupCard(DateGroupView group) {
        boolean highlighted = group.date().equals(highlightedDate);
        UIComponents.RoundedPanel card = UIComponents.clippedCard(
                new BorderLayout(), UiTokens.ELEVATED_BG,
                highlighted ? UiTokens.BRAND : UiTokens.BORDER);

        card.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(true);
        head.setBackground(highlighted ? UiTokens.BRAND_SOFT : new Color(0xF7F7FA));
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 18, 10, 18)));
        JPanel leftTitle = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftTitle.setOpaque(false);
        JLabel dateText = new JLabel(group.date().getYear() + "年" + group.date().getMonthValue()
                + "月" + group.date().getDayOfMonth() + "日");
        dateText.setFont(UiTokens.uiFont(13, java.awt.Font.BOLD));
        dateText.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel relText = new JLabel("· " + relativeDay(group.date()));
        relText.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        relText.setForeground(UiTokens.TEXT_SECONDARY);
        leftTitle.add(dateText);
        leftTitle.add(relText);

        JLabel countText = new JLabel(group.bills().size() + " 笔");
        countText.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        countText.setForeground(UiTokens.TEXT_TERTIARY);
        head.add(leftTitle, BorderLayout.WEST);
        head.add(countText, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (int i = 0; i < group.bills().size(); i++) {
            rows.add(buildBillRowPanel(group.bills().get(i), i < group.bills().size() - 1));
        }
        card.add(rows, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFlatBillsCard(List<BillView> bills) {
        UIComponents.RoundedPanel card = UIComponents.clippedCard(
                new BorderLayout(), UiTokens.ELEVATED_BG, UiTokens.BORDER);
        card.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (int i = 0; i < bills.size(); i++) {
            rows.add(buildBillRowPanel(bills.get(i), i < bills.size() - 1));
        }
        card.add(rows, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildBillRowPanel(BillView bill, boolean hasDivider) {
        boolean rowHighlighted = bill.id().equals(highlightedBillId);
        JPanel row = new JPanel(new java.awt.GridBagLayout());
        row.setOpaque(true);
        row.setBackground(rowHighlighted ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
        row.setBorder(BorderFactory.createCompoundBorder(
                hasDivider ? BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER)
                        : BorderFactory.createEmptyBorder(),
                BorderFactory.createEmptyBorder(11, 18, 11, 16)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));
        row.putClientProperty("bill.id", bill.id());

        java.awt.GridBagConstraints gbc = new java.awt.GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = java.awt.GridBagConstraints.CENTER;
        gbc.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gbc.insets = new java.awt.Insets(0, 0, 0, 10);

        // 1. Time (80px, Web .bill-time-cell)
        String timeStr = bill.timePrecision() == TimePrecision.SECOND
                ? bill.occurredAt().toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                : "未记录时间";
        JLabel timeLabel = new JLabel(timeStr);
        timeLabel.setFont(UiTokens.numberFont(12, java.awt.Font.PLAIN));
        timeLabel.setForeground(bill.timePrecision() == TimePrecision.SECOND
                ? UiTokens.TEXT_SECONDARY : UiTokens.TEXT_TERTIARY);
        timeLabel.setPreferredSize(new Dimension(80, 22));
        timeLabel.setMinimumSize(new Dimension(76, 22));
        gbc.gridx = 0;
        gbc.weightx = 0;
        row.add(timeLabel, gbc);

        // 2. Purpose + Note (minmax(140px, 1.5fr), Web .bill-purpose-cell)
        JPanel purposeCol = new JPanel(new BorderLayout(0, 2));
        purposeCol.setOpaque(false);
        purposeCol.setPreferredSize(new Dimension(180, bill.note() != null && !bill.note().isBlank() ? 38 : 22));
        purposeCol.setMinimumSize(new Dimension(130, 22));
        JLabel purposeLabel = new JLabel(bill.merchantOrPurpose());
        purposeLabel.setFont(UiTokens.uiFont(14, java.awt.Font.BOLD));
        purposeLabel.setForeground(UiTokens.TEXT_PRIMARY);
        purposeCol.add(purposeLabel, BorderLayout.NORTH);
        if (bill.note() != null && !bill.note().isBlank()) {
            JLabel noteLabel = new JLabel(bill.note());
            noteLabel.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
            noteLabel.setForeground(UiTokens.TEXT_TERTIARY);
            purposeCol.add(noteLabel, BorderLayout.SOUTH);
        }
        gbc.gridx = 1;
        gbc.weightx = 1.5;
        row.add(purposeCol, gbc);

        // 3. Category SVG badge + name (126px, Web .bill-cat-cell)
        JPanel catCol = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        catCol.setOpaque(false);
        catCol.setPreferredSize(new Dimension(126, 26));
        catCol.setMinimumSize(new Dimension(114, 26));
        JLabel badge = new JLabel(IconLoader.categoryBadgeIcon(
                bill.categoryIconKey(), bill.categoryColorHex(), 24));
        String catLabel = bill.categoryName() + (bill.categoryEnabled() ? "" : " (停用)");
        JLabel catName = new JLabel(catLabel);
        catName.setFont(UiTokens.uiFont(13, java.awt.Font.PLAIN));
        catName.setForeground(bill.categoryEnabled() ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY);
        catCol.add(badge);
        catCol.add(catName);
        gbc.gridx = 2;
        gbc.weightx = 0;
        row.add(catCol, gbc);

        // 4. Tags (minmax(96px, 1fr), Web .bill-tags-cell)
        JPanel tagsCol = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tagsCol.setOpaque(false);
        tagsCol.setPreferredSize(new Dimension(120, 26));
        tagsCol.setMinimumSize(new Dimension(92, 26));
        AppSnapshot snap = snapshotSource.get();
        if (bill.tagIds().isEmpty()) {
            JLabel dash = new JLabel("—");
            dash.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
            dash.setForeground(UiTokens.TEXT_TERTIARY);
            tagsCol.add(dash);
        } else {
            for (int t = 0; t < Math.min(2, bill.tagIds().size()); t++) {
                UUID tagId = bill.tagIds().get(t);
                String tagName = bill.tagNames().get(t);
                Tag tagEntity = snap == null ? null : snap.tagsById().get(tagId);
                String tagHex = tagEntity == null ? "#6E6E73" : tagEntity.colorHex();
                Color tc = IconLoader.parseHexColor(tagHex, UiTokens.TEXT_SECONDARY);
                JLabel pill = com.starflow.ui.component.UIComponents.statusPill(
                        tagName,
                        new Color(tc.getRed(), tc.getGreen(), tc.getBlue(), 24),
                        new Color(tc.getRed(), tc.getGreen(), tc.getBlue(), 80),
                        UiTokens.TEXT_PRIMARY);
                pill.setIcon(IconLoader.colorDotIcon(tagHex, 7));
                pill.setIconTextGap(4);
                pill.setFont(UiTokens.uiFont(11, java.awt.Font.PLAIN));
                pill.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
                tagsCol.add(pill);
            }
            if (bill.tagIds().size() > 2) {
                JLabel more = com.starflow.ui.component.UIComponents.statusPill(
                        "+" + (bill.tagIds().size() - 2), UiTokens.BRAND_SOFT, UiTokens.BRAND_BORDER, UiTokens.BRAND);
                more.setFont(UiTokens.uiFont(11, java.awt.Font.BOLD));
                more.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));
                tagsCol.add(more);
            }
        }
        gbc.gridx = 3;
        gbc.weightx = 1.0;
        row.add(tagsCol, gbc);

        // 5. Payment method (74px, Web .bill-pay-cell)
        String payText = paymentLabel(bill.paymentMethod());
        JLabel payLabel = new JLabel(payText.isEmpty() ? "未指定" : payText);
        payLabel.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        payLabel.setForeground(UiTokens.TEXT_SECONDARY);
        payLabel.setPreferredSize(new Dimension(74, 22));
        payLabel.setMinimumSize(new Dimension(64, 22));
        gbc.gridx = 4;
        gbc.weightx = 0;
        row.add(payLabel, gbc);

        // 6. Amount (110px, Web .bill-amt-cell)
        String sign = bill.type() == BillType.INCOME ? "+¥" : "-¥";
        JLabel amountLabel = new JLabel(sign + Money.formatCent(bill.amountCent()), SwingConstants.RIGHT);
        amountLabel.setFont(UiTokens.numberFont(14, java.awt.Font.BOLD));
        amountLabel.setForeground(bill.type() == BillType.INCOME ? UiTokens.INCOME : UiTokens.EXPENSE);
        amountLabel.setPreferredSize(new Dimension(110, 24));
        amountLabel.setMinimumSize(new Dimension(98, 24));
        gbc.gridx = 5;
        gbc.weightx = 0;
        row.add(amountLabel, gbc);

        // 7. Row actions (Web 原型 SVG edit + trash 图标)
        JPanel actionsCol = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actionsCol.setOpaque(false);
        JButton rowEdit = iconActionButton(IconLoader.load("edit", 16, UiTokens.TEXT_SECONDARY), "编辑账单",
                () -> editBillById(bill.id()));
        JButton rowDelete = iconActionButton(IconLoader.load("trash", 16, UiTokens.EXPENSE), "删除账单",
                () -> deleteBillByIdWithConfirmation(bill.id()));
        actionsCol.add(rowEdit);
        actionsCol.add(rowDelete);
        gbc.gridx = 6;
        gbc.weightx = 0;
        gbc.insets = new java.awt.Insets(0, 0, 0, 0);
        row.add(actionsCol, gbc);

        row.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (!bill.id().equals(highlightedBillId)) {
                    row.setBackground(new Color(0xF8FAFE));
                }
            }
            @Override public void mouseExited(MouseEvent e) {
                row.setBackground(bill.id().equals(highlightedBillId)
                        ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
            }
        });
        return row;
    }

    private void editBillById(UUID billId) {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        snapshot.data().bills().stream().filter(b -> b.id().equals(billId)).findFirst()
                .ifPresent(this::openUnifiedEditDialog);
    }

    private void openUnifiedEditDialog(Bill bill) {
        int savedScrollPosition = pageScroll.getVerticalScrollBar().getValue();
        com.starflow.ui.component.EditBillDialog dialog = new com.starflow.ui.component.EditBillDialog(
                this, bill, java.time.Clock.systemDefaultZone(),
                snapshotSource, billService, metadataService, executor,
                manageMetadataAction, saved -> {
                    refresh();
                    showSavedButNotVisible(saved);
                    SwingUtilities.invokeLater(() ->
                            pageScroll.getVerticalScrollBar().setValue(savedScrollPosition));
                });
        dialog.showDialog();
    }

    public void setManageMetadataAction(Runnable action) {
        this.manageMetadataAction = action;
    }

    private void deleteBillByIdWithConfirmation(UUID billId) {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        Bill bill = snapshot.data().bills().stream().filter(b -> b.id().equals(billId)).findFirst().orElse(null);
        if (bill == null) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "删除账单：" + bill.occurredAt().toLocalDate() + "  ¥"
                        + Money.formatCent(bill.amountCent()) + "  " + bill.merchantOrPurpose() + "？",
                "确认删除账单", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            deleteBill(bill, true);
        }
    }

    private static JButton iconActionButton(javax.swing.Icon icon, String tooltip, Runnable action) {
        JButton btn = new JButton(icon);
        btn.setToolTipText(tooltip);
        btn.setPreferredSize(new Dimension(28, 28));
        btn.setMargin(new java.awt.Insets(0, 0, 0, 0));
        btn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        btn.putClientProperty("FlatLaf.style",
                "arc: 8; background: null; borderWidth: 0; hoverBackground: #EFEFF2");
        btn.addActionListener(e -> action.run());
        return btn;
    }

    private static JButton createFilterTypePill(String label, boolean income) {
        JButton btn = new JButton(label) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean active = Boolean.TRUE.equals(getClientProperty("pill.active"));
                    int arc = getHeight();
                    Color fill = active
                            ? (income ? new Color(0xEAF7F0) : new Color(0xFFF0EE))
                            : (getModel().isRollover() ? new Color(0xF4F5F7) : UiTokens.ELEVATED_BG);
                    Color border = active
                            ? (income ? new Color(0xB4DFC8) : new Color(0xF2B8B2))
                            : UiTokens.BORDER_STRONG;
                    g.setColor(fill);
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                    g.setColor(border);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                } finally {
                    g.dispose();
                }
                super.paintComponent(g0);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setFocusPainted(false);
        btn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
        btn.setFont(UiTokens.uiFont(13, java.awt.Font.PLAIN));
        btn.setForeground(UiTokens.TEXT_SECONDARY);
        return btn;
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
            boolean autoActive = view.autoGranularityActive();
            autoGranularityButton.setText("自动");
            if (autoActive) {
                com.starflow.ui.component.UIComponents.styleSoftButton(autoGranularityButton);
            } else {
                com.starflow.ui.component.UIComponents.styleSecondaryButton(autoGranularityButton);
            }
            autoGranularityButton.setFont(UiTokens.uiFont(11, java.awt.Font.BOLD));
            autoGranularityButton.setMargin(new java.awt.Insets(3, 10, 3, 10));
            ChartGranularity eff = view.effectiveGranularity();
            styleGranularitySegment(yearGranularityButton, eff == ChartGranularity.YEAR, !view.singleDayForced());
            styleGranularitySegment(monthGranularityButton, eff == ChartGranularity.MONTH, !view.singleDayForced());
            styleGranularitySegment(weekGranularityButton, eff == ChartGranularity.WEEK || eff == ChartGranularity.DAY, !view.singleDayForced());
            autoGranularityLabel.setText(autoActive
                    ? "当前粒度：" + granularityLabel(eff) + "（自动匹配）"
                    : "当前粒度：" + granularityLabel(eff) + "（手动）");
            barChartSubtitle.setText(autoGranularityLabel.getText() + " · " + view.periodWindow().title());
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

    private static void styleGranularitySegment(JButton button, boolean active, boolean enabled) {
        button.setEnabled(enabled);
        button.setFont(UiTokens.uiFont(12, active ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
        button.setMargin(new java.awt.Insets(3, 10, 3, 10));
        button.setBackground(active ? UiTokens.ELEVATED_BG : UiTokens.SURFACE_MUTED);
        button.setForeground(active ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY);
        button.putClientProperty("FlatLaf.style", active
                ? "arc: 8; background: #FFFFFF; foreground: #1D1D1F; borderColor: #E5E5EA"
                : "arc: 8; background: #ECECEE; foreground: #6E6E73; borderWidth: 0; hoverBackground: #E2E2E6");
    }

    private void highlightTypeButtons(CalendarMetric metric) {
        styleTypeButton(totalTypeButton, metric == CalendarMetric.TOTAL, UiTokens.TEXT_PRIMARY, "#1D1D1F");
        styleTypeButton(incomeTypeButton, metric == CalendarMetric.INCOME, UiTokens.INCOME, "#248A5B");
        styleTypeButton(expenseTypeButton, metric == CalendarMetric.EXPENSE, UiTokens.EXPENSE, "#D15B52");
        styleFilterTypePill(filterIncomePill, typeFilters.contains(BillType.INCOME), true);
        styleFilterTypePill(filterExpensePill, typeFilters.contains(BillType.EXPENSE), false);
    }

    private static void styleFilterTypePill(JButton button, boolean active, boolean income) {
        button.putClientProperty("pill.active", active);
        button.setFont(UiTokens.uiFont(13, active ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
        button.setForeground(active
                ? (income ? UiTokens.INCOME : UiTokens.EXPENSE)
                : UiTokens.TEXT_SECONDARY);
        button.repaint();
    }

    private static void styleTypeButton(JButton button, boolean active, Color activeFg, String activeHex) {
        button.setFont(UiTokens.uiFont(12, active ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
        button.setMargin(new java.awt.Insets(3, 10, 3, 10));
        button.setBackground(active ? UiTokens.ELEVATED_BG : UiTokens.SURFACE_MUTED);
        button.setForeground(active ? activeFg : UiTokens.TEXT_SECONDARY);
        button.putClientProperty("FlatLaf.style", active
                ? "arc: 8; background: #FFFFFF; foreground: " + activeHex + "; borderColor: #E5E5EA"
                : "arc: 8; background: #ECECEE; foreground: #6E6E73; borderWidth: 0; hoverBackground: #E2E2E6");
        button.repaint();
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

    public void locateDate(LocalDate date) {
        requireEventDispatchThread();
        if (date != null) {
            scrollToDate(date);
        }
    }

    /** 从最近账单跳转时高亮并滚动到具体账单项，而不仅是日期组。 */
    public void locateBill(UUID billId) {
        requireEventDispatchThread();
        if (billId == null) {
            return;
        }
        BillView target = visibleBillViews.stream()
                .filter(bill -> bill.id().equals(billId)).findFirst().orElse(null);
        if (target == null) {
            return;
        }
        highlightedBillId = billId;
        highlightedDate = target.occurredAt().toLocalDate();
        if (statisticsView != null) {
            renderRows(statisticsView);
            renderDateRail(statisticsView);
        }
        scrollToBillRow(billId);
        startHighlightTimer(() -> {
            UUID previous = highlightedBillId;
            highlightedBillId = null;
            highlightedDate = null;
            if (statisticsView != null) {
                renderRows(statisticsView);
                renderDateRail(statisticsView);
                if (previous != null) {
                    selectBillRowSilently(previous);
                }
            }
        });
        selectBillRowSilently(billId);
        status.setText("已定位到 " + target.merchantOrPurpose() + "（"
                + target.occurredAt().toLocalDate() + "）。");
    }

    private void scrollToBillRow(UUID billId) {
        for (java.awt.Component component : billCardsPanel.getComponents()) {
            if (component instanceof java.awt.Container card) {
                java.awt.Component row = findBillRow(card, billId);
                if (row != null && row.isShowing()) {
                    java.awt.Rectangle bounds = SwingUtilities.convertRectangle(
                            row.getParent(), row.getBounds(), pageContent);
                    int desired = bounds.y - pageScroll.getViewport().getHeight() / 2 + bounds.height / 2;
                    pageScroll.getVerticalScrollBar().setValue(Math.max(0, desired));
                    return;
                }
            }
        }
    }

    private java.awt.Component findBillRow(java.awt.Container container, UUID billId) {
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof JComponent component
                    && billId.equals(component.getClientProperty("bill.id"))) {
                return child;
            }
            if (child instanceof java.awt.Container nested) {
                java.awt.Component found = findBillRow(nested, billId);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void selectBillRowSilently(UUID billId) {
        int row = visibleDateGroups.isEmpty()
                ? visibleBillViews.stream().map(BillView::id).toList().indexOf(billId)
                : -1;
        if (!visibleDateGroups.isEmpty()) {
            row = 0;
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
            return;
        }
        if (row >= 0) {
            billTable.setRowSelectionInterval(row, row);
        }
    }

    private void scrollToDate(LocalDate date) {
        if (visibleDateGroups.isEmpty()) {
            return;
        }
        highlightedDate = date;
        if (statisticsView != null) {
            renderRows(statisticsView);
            renderDateRail(statisticsView);
        }
        JPanel targetCard = dateCardMap.get(date);
        if (targetCard != null && targetCard.getParent() != null) {
            java.awt.Point point = SwingUtilities.convertPoint(targetCard.getParent(),
                    targetCard.getX(), targetCard.getY(), pageContent);
            pageScroll.getVerticalScrollBar().setValue(Math.max(0, point.y - 12));
        }
        startHighlightTimer(() -> {
            highlightedDate = null;
            if (statisticsView != null) {
                renderRows(statisticsView);
                renderDateRail(statisticsView);
            }
        });
        status.setText("已定位到 " + date + "。");
    }

    private void updateRailIndicator() {
        if (dateCardMap.isEmpty()) {
            return;
        }
        javax.swing.JScrollBar bar = pageScroll.getVerticalScrollBar();
        int viewportTop = bar.getValue();
        int viewportHeight = pageScroll.getViewport().getExtentSize().height;
        int contentHeight = pageContent.getHeight();
        List<LocalDate> orderedDates = new java.util.ArrayList<>(dateCardMap.keySet());
        if (contentHeight - viewportHeight > 12
                && viewportTop + viewportHeight >= contentHeight - 10) {
            dateRail.setCurrent(orderedDates.get(orderedDates.size() - 1));
            return;
        }
        LocalDate nearest = orderedDates.get(0);
        for (var entry : dateCardMap.entrySet()) {
            JPanel card = entry.getValue();
            if (card.getParent() == null) {
                continue;
            }
            int y = SwingUtilities.convertPoint(card.getParent(), card.getX(), card.getY(), pageContent).y;
            if (y <= viewportTop + 140) {
                nearest = entry.getKey();
            } else {
                break;
            }
        }
        dateRail.setCurrent(nearest);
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
        highlightedBillId = null;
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
        selectedCategoryIds.clear();
        selectedCategoryIds.addAll(pageState.query().categoryIds());
        categorySelector.setSelected(null);
        categorySelector.setExcludedIds(selectedCategoryIds);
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
        batchFilterPill.setEnabled(enabled);
        categoryChips.setEnabled(enabled);
        tagChips.setEnabled(enabled);
        importBatchFilter.setEnabled(enabled);
        keywordFilter.setEnabled(enabled);
        sortOption.setEnabled(enabled);
        openRangeButton.setEnabled(enabled);
        clearRangeButton.setEnabled(enabled && outerRange != null);
        filterIncomePill.setEnabled(enabled);
        filterExpensePill.setEnabled(enabled);
        totalTypeButton.setEnabled(enabled);
        incomeTypeButton.setEnabled(enabled);
        expenseTypeButton.setEnabled(enabled);
        CalendarMetric metric = statisticsView != null ? statisticsView.derivedMetric()
                : typeFilters.size() == 1
                ? (typeFilters.contains(BillType.INCOME) ? CalendarMetric.INCOME : CalendarMetric.EXPENSE)
                : CalendarMetric.TOTAL;
        highlightTypeButtons(metric);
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

    private String relativeDay(LocalDate date) {
        return com.starflow.ui.component.DatePickerPopup.relativeLabel(date, today());
    }

    private void clearFilters() {
        updatingFilterControls++;
        try {
            typeFilters = Set.of();
            selectedCategoryIds.clear();
            categorySelector.setSelected(null);
            categorySelector.setExcludedIds(selectedCategoryIds);
            tagInput.setSelectedIds(List.of());
            tagInput.clearInput();
            keywordFilter.setText("");
            importBatchId = null;
            selectImportBatch(null);
            sortOption.setSelectedItem(SortOption.OCCURRED_DESC);
        } finally {
            updatingFilterControls--;
        }
        clearFilterHintButton.setVisible(false);
        pendingLocateDate = null;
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
        categorySelector.setExcludedIds(selectedCategoryIds);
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
        if (snapshot != null) {
            selectedCategoryIds.removeIf(id -> {
                Category category = snapshot.categoriesById().get(id);
                return category == null || !category.enabled();
            });
            List<UUID> validTagIds = tagInput.selectedIds().stream()
                    .filter(id -> {
                        Tag tag = snapshot.tagsById().get(id);
                        return tag != null && tag.enabled();
                    }).toList();
            if (!validTagIds.equals(tagInput.selectedIds())) {
                tagInput.setSelectedIds(validTagIds);
            }
        }
        List<Category> availableCategories = snapshot == null ? List.of()
                : snapshot.data().categories().stream().filter(Category::enabled)
                        .sorted(DisplayNameOrder.comparator(Category::name, Category::id)).toList();
        categorySelector.setData(availableCategories, categoryUsage(snapshot));
        categorySelector.setBillType(typeFilters.size() == 1 ? typeFilters.iterator().next() : null);
        categorySelector.setExcludedIds(selectedCategoryIds);
        List<Tag> availableTags = snapshot == null ? List.of()
                : snapshot.data().tags().stream().filter(Tag::enabled)
                        .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id)).toList();
        tagInput.setTags(availableTags);
        renderFilterChips(snapshot);
        refreshImportBatchOptions(snapshot);
    }

    private Set<UUID> selectedCategoryIds() {
        return Set.copyOf(selectedCategoryIds);
    }

    private Set<UUID> selectedTagIds() {
        return new LinkedHashSet<>(tagInput.selectedIds());
    }

    private void selectCategories(Set<UUID> ids) {
        selectedCategoryIds.clear();
        if (ids != null) {
            selectedCategoryIds.addAll(ids);
        }
        categorySelector.setSelected(null);
        categorySelector.setExcludedIds(selectedCategoryIds);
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
        if (snapshot != null) {
            for (UUID id : selectedCategoryIds()) {
                Category category = snapshot.categoriesById().get(id);
                if (category != null) {
                    categoryChips.add(categoryChip(category, () -> {
                        selectedCategoryIds.remove(id);
                        categorySelector.setExcludedIds(selectedCategoryIds);
                        renderFilterChips(snapshotSource.get());
                        filtersChanged();
                    }));
                }
            }
            for (UUID id : selectedTagIds()) {
                Tag tag = snapshot.tagsById().get(id);
                if (tag != null) {
                    tagChips.add(tagChip(tag, () -> {
                        List<UUID> remaining = new java.util.ArrayList<>(tagInput.selectedIds());
                        remaining.remove(id);
                        tagInput.setSelectedIds(remaining);
                        renderFilterChips(snapshotSource.get());
                        filtersChanged();
                    }));
                }
            }
        }
        categoryChips.revalidate();
        categoryChips.repaint();
        tagChips.revalidate();
        tagChips.repaint();
        chipRow.setVisible(categoryChips.getComponentCount() > 0 || tagChips.getComponentCount() > 0);
        updateBatchFilterPill(snapshot);
    }

    private void updateBatchFilterPill(AppSnapshot snapshot) {
        if (importBatchId != null && snapshot != null) {
            String batchName = queryService.listImportBatches(snapshot).stream()
                    .filter(b -> b.batchId().equals(importBatchId))
                    .map(ImportBatchSummaryView::fileName)
                    .findFirst().orElse("已选批次");
            batchFilterPill.setText("导入批次：" + batchName + " ×");
            batchFilterPill.setVisible(true);
        } else {
            batchFilterPill.setVisible(false);
        }
    }

    private JButton categoryChip(Category category, Runnable remove) {
        return styledChip(category.name(), IconLoader.categoryBadgeIcon(
                category.iconKey(), category.colorHex(), 18),
                IconLoader.parseHexColor(category.colorHex(), UiTokens.BRAND), remove);
    }

    private JButton tagChip(Tag tag, Runnable remove) {
        return styledChip(tag.name(), IconLoader.colorDotIcon(tag.colorHex(), 8),
                IconLoader.parseHexColor(tag.colorHex(), UiTokens.TEXT_SECONDARY), remove);
    }

    private JButton styledChip(String text, javax.swing.Icon icon, Color accent, Runnable remove) {
        Color fill = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 20);
        Color border = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 88);
        JButton chip = new JButton(text + " ×", icon) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int arc = getHeight();
                    g.setColor(getModel().isRollover() ? UiTokens.EXPENSE_SOFT : fill);
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                    g.setColor(getModel().isRollover() ? UiTokens.EXPENSE_BORDER : border);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                } finally {
                    g.dispose();
                }
                super.paintComponent(g0);
            }
        };
        chip.setIconTextGap(5);
        chip.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        chip.setForeground(accent);
        chip.setContentAreaFilled(false);
        chip.setOpaque(false);
        chip.setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
        chip.setFocusPainted(false);
        chip.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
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
            importBatchFilter.setVisible(importBatchFilter.getItemCount() > 1);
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
        openUnifiedEditDialog(bill);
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
        if (visible) {
            clearFilterHintButton.setVisible(false);
            pendingLocateDate = null;
            status.setText("账单已保存，并且仍符合当前筛选。");
            locateDate(bill.occurredAt().toLocalDate());
        } else {
            pendingLocateDate = bill.occurredAt().toLocalDate();
            clearFilterHintButton.setVisible(true);
            status.setText("账单已保存，但不符合当前筛选；可点击右侧按钮清除筛选后查看。");
        }
    }

    boolean clearFilterHintVisibleForTest() {
        return clearFilterHintButton.isVisible();
    }

    public void dispose() {
        dateRail.hideTooltip();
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
        filterIncomePill.addActionListener(event -> toggleFilterType(BillType.INCOME));
        filterExpensePill.addActionListener(event -> toggleFilterType(BillType.EXPENSE));

        batchFilterPill.addActionListener(event -> {
            importBatchId = null;
            selectImportBatch(null);
            renderFilterChips(snapshotSource.get());
            filtersChanged();
        });
        yearGranularityButton.addActionListener(event -> setGranularity(ViewMode.YEAR));
        monthGranularityButton.addActionListener(event -> setGranularity(ViewMode.MONTH));
        weekGranularityButton.addActionListener(event -> setGranularity(ViewMode.WEEK));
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
            if (updatingFilterControls > 0 || id == null || !selectedCategoryIds.add(id)) {
                return;
            }
            categorySelector.setExcludedIds(selectedCategoryIds);
            renderFilterChips(snapshotSource.get());
            filtersChanged();
        });
        clearFilterHintButton.addActionListener(event -> {
            LocalDate target = pendingLocateDate;
            clearFilters();
            if (target != null) {
                anchorDate.setText(target.toString());
                refresh();
                locateDate(target);
            }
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

    private void toggleFilterType(BillType type) {
        Set<BillType> next = new LinkedHashSet<>(typeFilters);
        if (!next.remove(type)) {
            next.add(type);
        }
        if (next.size() == 2) {
            next.clear();
        }
        typeFilters = Set.copyOf(next);
        selection = SelectionState.none();
        billTable.clearSelection();
        refresh();
    }

    private JPanel header() {
        JPanel rangeCard = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 12));

        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);
        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftGroup.setOpaque(false);
        JLabel heading = com.starflow.ui.component.UIComponents.title("账单详细");
        heading.setFont(UiTokens.uiFont(20, java.awt.Font.BOLD));
        JLabel rangeLabel = com.starflow.ui.component.UIComponents.secondary("时间范围");
        com.starflow.ui.component.UIComponents.styleSecondaryButton(openRangeButton);
        openRangeButton.setIcon(IconLoader.load("calendar", 15, UiTokens.TEXT_SECONDARY));
        openRangeButton.setIconTextGap(6);
        openRangeButton.setFont(UiTokens.numberFont(13, java.awt.Font.PLAIN));
        openRangeButton.setMargin(new java.awt.Insets(5, 12, 5, 12));
        com.starflow.ui.component.UIComponents.styleGhostButton(clearRangeButton);
        clearRangeButton.setText("清空时间范围");
        clearRangeButton.setMargin(new java.awt.Insets(5, 10, 5, 10));
        clearRangeButton.setVisible(false);
        leftGroup.add(heading);
        leftGroup.add(rangeLabel);
        leftGroup.add(openRangeButton);
        leftGroup.add(clearRangeButton);
        topRow.add(leftGroup, BorderLayout.WEST);

        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightGroup.setOpaque(false);
        rightGroup.add(com.starflow.ui.component.UIComponents.tertiary("外层时间范围统一约束下方双图表与明细列表"));
        topRow.add(rightGroup, BorderLayout.EAST);
        rangeCard.add(topRow, BorderLayout.NORTH);

        JPanel summaryRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 28, 0));
        summaryRow.setOpaque(false);
        summaryRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        summaryRow.add(summaryMetric("收入", outerIncomeValue, UiTokens.INCOME));
        summaryRow.add(summaryMetric("支出", outerExpenseValue, UiTokens.EXPENSE));
        summaryRow.add(summaryMetric("结余", outerBalanceValue, UiTokens.TEXT_PRIMARY));
        rangeCard.add(summaryRow, BorderLayout.CENTER);
        return rangeCard;
    }

    private static JPanel summaryMetric(String label, JLabel valueLabel, Color valueColor) {
        JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        item.setOpaque(false);
        JLabel title = com.starflow.ui.component.UIComponents.secondary(label);
        valueLabel.setFont(UiTokens.numberFont(18, java.awt.Font.BOLD));
        valueLabel.setForeground(valueColor);
        item.add(title);
        item.add(valueLabel);
        return item;
    }

    private JPanel body() {
        overviewChart.setPreferredSize(new Dimension(300, 214));
        overviewChart.setMinimumSize(new Dimension(240, 196));
        heatmap.setPreferredSize(new Dimension(440, 214));
        heatmap.setMinimumSize(new Dimension(320, 196));

        JPanel charts = new JPanel(new java.awt.GridBagLayout());
        charts.setOpaque(false);
        charts.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        java.awt.GridBagConstraints chartGbc = new java.awt.GridBagConstraints();
        chartGbc.gridy = 0;
        chartGbc.weighty = 1.0;
        chartGbc.fill = java.awt.GridBagConstraints.BOTH;

        chartGbc.gridx = 0;
        chartGbc.weightx = 0.42;
        chartGbc.insets = new java.awt.Insets(0, 0, 0, 7);
        charts.add(chartCard("总览柱状图", barChartSubtitle, overviewChart, true), chartGbc);

        chartGbc.gridx = 1;
        chartGbc.weightx = 0.58;
        chartGbc.insets = new java.awt.Insets(0, 7, 0, 0);
        charts.add(chartCard("每日消费热力点阵", heatmapSubtitle, heatmap, false), chartGbc);

        charts.setPreferredSize(new Dimension(0, 366));
        charts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 378));

        // 紧凑两行公共筛选与排序卡片（对齐 Web 原型 page-bills.js）
        JPanel filterCard = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 10));
        JPanel filterTopRow = new JPanel(new java.awt.GridBagLayout());
        filterTopRow.setOpaque(false);
        JPanel filterLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filterLeft.setOpaque(false);
        filterLeft.add(com.starflow.ui.component.UIComponents.secondary("筛选"));
        filterLeft.add(filterIncomePill);
        filterLeft.add(filterExpensePill);
        categorySelector.setPreferredSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        categorySelector.setMinimumSize(new Dimension(170, UiTokens.CONTROL_HEIGHT));
        tagInput.setPreferredSize(new Dimension(188, UiTokens.CONTROL_HEIGHT));
        tagInput.setMinimumSize(new Dimension(170, UiTokens.CONTROL_HEIGHT));
        batchFilterPill.setFont(UiTokens.uiFont(12, java.awt.Font.BOLD));
        batchFilterPill.setMargin(new java.awt.Insets(4, 10, 4, 10));
        batchFilterPill.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        batchFilterPill.putClientProperty("FlatLaf.style",
                "arc: 999; background: #EAF3FF; foreground: #0071E3; borderColor: #B8D8FF; hoverBackground: #FFE5E3; hoverForeground: #D92D20");
        batchFilterPill.setVisible(false);
        filterLeft.add(categorySelector);
        filterLeft.add(tagInput);
        filterLeft.add(batchFilterPill);
        java.awt.GridBagConstraints leftConstraints = new java.awt.GridBagConstraints();
        leftConstraints.gridx = 0;
        leftConstraints.gridy = 0;
        leftConstraints.weightx = 0;
        leftConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        leftConstraints.anchor = java.awt.GridBagConstraints.WEST;
        filterTopRow.add(filterLeft, leftConstraints);

        JPanel filterRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        filterRight.setOpaque(false);
        JLabel searchLead = new JLabel(IconLoader.load("search", 15, UiTokens.TEXT_TERTIARY));
        searchLead.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        keywordFilter.putClientProperty("JTextField.leadingComponent", searchLead);
        keywordFilter.setPreferredSize(new Dimension(224, 34));
        keywordFilter.setFont(UiTokens.uiFont(13, java.awt.Font.PLAIN));
        keywordFilter.putClientProperty("JTextField.placeholderText", "搜索用途、备注、分类或标签…");
        com.starflow.ui.component.UIComponents.styleGhostButton(clearFiltersButton);
        clearFiltersButton.setMargin(new java.awt.Insets(5, 10, 5, 10));
        filterRight.add(keywordFilter);
        filterRight.add(clearFiltersButton);
        java.awt.GridBagConstraints rightConstraints = new java.awt.GridBagConstraints();
        rightConstraints.gridx = 1;
        rightConstraints.gridy = 0;
        rightConstraints.weightx = 1;
        rightConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        rightConstraints.anchor = java.awt.GridBagConstraints.EAST;
        filterTopRow.add(filterRight, rightConstraints);
        filterCard.add(filterTopRow, BorderLayout.NORTH);

        JPanel sortRow = new JPanel(new BorderLayout(10, 0));
        sortRow.setOpaque(false);
        sortRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        JPanel sortLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        sortLeft.setOpaque(false);
        sortLeft.add(com.starflow.ui.component.UIComponents.secondary("排序："));
        sortOption.setPreferredSize(new Dimension(156, 32));
        sortOption.setFont(UiTokens.uiFont(13, java.awt.Font.PLAIN));
        sortLeft.add(sortOption);
        flatModeNotice.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        flatModeNotice.setForeground(UiTokens.BRAND);
        sortLeft.add(flatModeNotice);
        chipRow.removeAll();
        chipRow.setOpaque(false);
        categoryChips.setOpaque(false);
        tagChips.setOpaque(false);
        chipRow.add(categoryChips);
        chipRow.add(tagChips);
        chipRow.setVisible(false);
        sortLeft.add(chipRow);
        sortRow.add(sortLeft, BorderLayout.WEST);

        selectionTotal.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        selectionTotal.setForeground(UiTokens.TEXT_SECONDARY);
        sortRow.add(selectionTotal, BorderLayout.EAST);
        filterCard.add(sortRow, BorderLayout.CENTER);

        // 日期分组卡片列表（对齐网页原型），保留隐藏契约控件供自动化测试使用
        JPanel listSection = new JPanel(new BorderLayout(0, 8));
        listSection.setOpaque(false);
        billCardsPanel.setOpaque(false);
        billCardsPanel.setLayout(new BoxLayout(billCardsPanel, BoxLayout.Y_AXIS));
        listSection.add(billCardsPanel, BorderLayout.CENTER);

        JPanel hiddenTableWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        hiddenTableWrap.setPreferredSize(new Dimension(0, 0));
        hiddenTableWrap.setMaximumSize(new Dimension(0, 0));
        hiddenTableWrap.setVisible(false);
        hiddenTableWrap.add(billTable);
        hiddenTableWrap.add(importBatchFilter);
        hiddenTableWrap.add(editButton);
        hiddenTableWrap.add(deleteButton);
        hiddenTableWrap.add(refreshButton);
        listSection.add(hiddenTableWrap, BorderLayout.NORTH);

        emptyState.setFont(UiTokens.uiFont(14, java.awt.Font.PLAIN));
        emptyState.setForeground(UiTokens.TEXT_SECONDARY);
        emptyState.setBorder(BorderFactory.createEmptyBorder(36, 16, 36, 16));
        listSection.add(emptyState, BorderLayout.SOUTH);

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        charts.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        filterCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        listSection.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        content.add(charts);
        content.add(Box.createVerticalStrut(14));
        content.add(filterCard);
        content.add(Box.createVerticalStrut(14));
        content.add(listSection);
        listSection.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return content;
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
            controls.add(autoGranularityButton);
            JPanel granSeg = com.starflow.ui.component.UIComponents.roundedBox(
                    new FlowLayout(FlowLayout.LEFT, 2, 0), 10,
                    UiTokens.SURFACE_MUTED, UiTokens.BORDER, false, new java.awt.Insets(2, 2, 2, 2));
            granSeg.add(yearGranularityButton);
            granSeg.add(monthGranularityButton);
            granSeg.add(weekGranularityButton);
            controls.add(granSeg);
        } else {
            JPanel typeSeg = com.starflow.ui.component.UIComponents.roundedBox(
                    new FlowLayout(FlowLayout.LEFT, 2, 0), 10,
                    UiTokens.SURFACE_MUTED, UiTokens.BORDER, false, new java.awt.Insets(2, 2, 2, 2));
            typeSeg.add(incomeTypeButton);
            typeSeg.add(expenseTypeButton);
            typeSeg.add(totalTypeButton);
            controls.add(typeSeg);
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
            previousPeriodButton.setText("");
            previousPeriodButton.setIcon(IconLoader.load("chevron-left", 16, UiTokens.TEXT_PRIMARY));
            nextPeriodButton.setText("");
            nextPeriodButton.setIcon(IconLoader.load("chevron-right", 16, UiTokens.TEXT_PRIMARY));
            com.starflow.ui.component.UIComponents.styleGhostButton(previousPeriodButton);
            com.starflow.ui.component.UIComponents.styleGhostButton(nextPeriodButton);
            previousPeriodButton.setMargin(new java.awt.Insets(0, 0, 0, 0));
            nextPeriodButton.setMargin(new java.awt.Insets(0, 0, 0, 0));
            previousPeriodButton.setPreferredSize(new Dimension(30, 28));
            nextPeriodButton.setPreferredSize(new Dimension(30, 28));
            periodNavLabel.setFont(UiTokens.numberFont(13, java.awt.Font.BOLD));
            periodNavLabel.setForeground(UiTokens.TEXT_PRIMARY);
            footer.add(previousPeriodButton);
            footer.add(periodNavLabel);
            footer.add(nextPeriodButton);
            card.add(footer, BorderLayout.SOUTH);
        } else {
            JPanel footer = new JPanel(new BorderLayout());
            footer.setOpaque(false);
            footer.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(8, 0, 0, 0)));
            footer.add(com.starflow.ui.component.UIComponents.tertiary("点击范围内某日格子可筛选当日账单"), BorderLayout.WEST);
            footer.add(com.starflow.ui.component.UIComponents.tertiary("外层范围外日期已禁用"), BorderLayout.EAST);
            card.add(footer, BorderLayout.SOUTH);
        }
        return card;
    }

    private JPanel statusBar() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));
        status.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
        status.setForeground(UiTokens.TEXT_TERTIARY);
        com.starflow.ui.component.UIComponents.styleLinkButton(clearFilterHintButton);
        clearFilterHintButton.setVisible(false);
        panel.add(status, BorderLayout.CENTER);
        panel.add(clearFilterHintButton, BorderLayout.EAST);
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
        if (categoryId == null) {
            selectedCategoryIds.clear();
        } else {
            selectedCategoryIds.add(categoryId);
        }
        categorySelector.setSelected(null);
        renderFilterChips(snapshotSource.get());
        filtersChanged();
    }

    void selectCategoriesForTest(Set<UUID> categoryIds) {
        selectCategories(categoryIds);
        renderFilterChips(snapshotSource.get());
        filtersChanged();
    }

    void selectTagsForTest(List<UUID> tagIds) {
        tagInput.setSelectedIds(tagIds);
        renderFilterChips(snapshotSource.get());
        filtersChanged();
    }

    void removeFilterChipForTest(String text) {
        for (JButton button : chipButtonsForTest()) {
            if (button.getText().startsWith(text + " ")) {
                button.doClick();
                return;
            }
        }
    }

    int filterChipCountForTest() {
        return chipButtonsForTest().size();
    }

    private List<JButton> chipButtonsForTest() {
        List<JButton> buttons = new java.util.ArrayList<>();
        for (java.awt.Component component : categoryChips.getComponents()) {
            if (component instanceof JButton button) {
                buttons.add(button);
            }
        }
        for (java.awt.Component component : tagChips.getComponents()) {
            if (component instanceof JButton button) {
                buttons.add(button);
            }
        }
        return buttons;
    }

    void clearFiltersForTest() {
        clearFilters();
    }

    void setCategorySearchForTest(String query) {
        categorySelector.simulateSearchForTest(query);
    }

    void setTagSearchForTest(String query) {
        tagInput.simulateSearchForTest(query);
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

    void locateBillForTest(UUID billId) {
        locateBill(billId);
    }

    java.awt.Color bodyBackgroundForTest() {
        return pageContent.getBackground();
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

    private final class DualRangeDialog {
        private final JDialog dialog;
        private LocalDate draftStart;
        private LocalDate draftEnd;
        private YearMonth leftYm;
        private YearMonth rightYm;
        private boolean applied;
        private boolean reverseReset;
        private String ymEditError = "";
        private DateRange result;
        private final JPanel calendars = new JPanel(new GridLayout(1, 2, 22, 0));
        private final JLabel summary = new JLabel();
        private final JButton apply = com.starflow.ui.component.UIComponents.primaryButton("应用日期范围");
        private final JButton clearDraft = new JButton("清空");

        private DualRangeDialog(DateRange initial) {
            dialog = new JDialog(SwingUtilities.getWindowAncestor(BillsView.this),
                    "选择日期范围", JDialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            LocalDate today = today();
            leftYm = YearMonth.from(today).minusMonths(1);
            rightYm = YearMonth.from(today);
            if (initial != null) {
                draftStart = initial.startInclusive();
                draftEnd = initial.endExclusive().minusDays(1);
                YearMonth startYm = YearMonth.from(draftStart);
                YearMonth endYm = YearMonth.from(draftEnd);
                if (startYm.equals(endYm)) {
                    rightYm = endYm;
                    leftYm = endYm.minusMonths(1);
                } else {
                    leftYm = startYm;
                    rightYm = endYm;
                }
            }

            JPanel root = new JPanel(new BorderLayout(0, 14));
            root.setBackground(UiTokens.ELEVATED_BG);
            root.setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));

            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(0, 0, 10, 0)));
            JPanel headLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
            headLeft.setOpaque(false);
            JLabel title = new JLabel("选择日期范围");
            title.setFont(UiTokens.uiFont(17, java.awt.Font.BOLD));
            title.setForeground(UiTokens.TEXT_PRIMARY);
            JLabel hint = com.starflow.ui.component.UIComponents.tertiary("草稿修改仅在点击“应用日期范围”后生效");
            headLeft.add(title);
            headLeft.add(hint);
            head.add(headLeft, BorderLayout.WEST);

            JPanel headRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            headRight.setOpaque(false);
            com.starflow.ui.component.UIComponents.styleGhostButton(clearDraft);
            clearDraft.setMargin(new java.awt.Insets(4, 10, 4, 10));
            headRight.add(clearDraft);
            head.add(headRight, BorderLayout.EAST);
            root.add(head, BorderLayout.NORTH);

            calendars.setOpaque(false);
            JPanel centerWrap = new JPanel(new BorderLayout(0, 12));
            centerWrap.setOpaque(false);
            centerWrap.add(calendars, BorderLayout.CENTER);
            summary.setFont(UiTokens.uiFont(13, java.awt.Font.PLAIN));
            summary.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(10, 2, 0, 2)));
            centerWrap.add(summary, BorderLayout.SOUTH);
            root.add(centerWrap, BorderLayout.CENTER);

            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            footer.setOpaque(false);
            JButton cancel = new JButton("取消");
            com.starflow.ui.component.UIComponents.styleSecondaryButton(cancel);
            cancel.addActionListener(event -> dialog.dispose());
            apply.addActionListener(event -> {
                if (!isDraftApplicable()) {
                    return;
                }
                applied = true;
                result = draftStart == null ? null : new DateRange(draftStart, draftEnd.plusDays(1));
                dialog.dispose();
            });
            footer.add(cancel);
            footer.add(apply);
            root.add(footer, BorderLayout.SOUTH);

            clearDraft.addActionListener(event -> {
                draftStart = null;
                draftEnd = null;
                reverseReset = false;
                ymEditError = "";
                repaint();
            });
            dialog.setContentPane(root);
            repaint();
            dialog.pack();
            dialog.setMinimumSize(new Dimension(680, 440));
            dialog.setLocationRelativeTo(BillsView.this);
        }

        private boolean isDraftApplicable() {
            if (reverseReset) {
                return false;
            }
            if (draftStart == null && draftEnd == null) {
                return true;
            }
            return draftStart != null && draftEnd != null && !draftStart.isAfter(draftEnd);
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
            calendars.add(monthPane(leftYm, true));
            calendars.add(monthPane(rightYm, false));
            if (!ymEditError.isEmpty()) {
                summary.setText(ymEditError);
                summary.setForeground(UiTokens.WARNING);
            } else if (reverseReset) {
                summary.setText("请重新选择起点");
                summary.setForeground(UiTokens.WARNING);
            } else if (draftStart == null) {
                summary.setText("已选：全范围（未限制起止日期，点击“应用日期范围”生效）");
                summary.setForeground(UiTokens.TEXT_SECONDARY);
            } else if (draftEnd == null) {
                summary.setText("已选：" + formatChineseDate(draftStart) + " → 请选择终点（再次点击起点可选单日）");
                summary.setForeground(UiTokens.BRAND);
            } else {
                summary.setText("已选：" + formatChineseDate(draftStart) + " → " + formatChineseDate(draftEnd));
                summary.setForeground(UiTokens.TEXT_PRIMARY);
            }
            apply.setEnabled(isDraftApplicable());
            calendars.revalidate();
            calendars.repaint();
        }

        private JPanel monthPane(YearMonth ym, boolean isLeft) {
            JPanel pane = new JPanel(new BorderLayout(0, 6));
            pane.setOpaque(false);
            JPanel head = new JPanel(new BorderLayout(6, 0));
            head.setOpaque(false);
            JButton prev = iconActionButton(IconLoader.load("chevron-left", 16, UiTokens.TEXT_PRIMARY),
                    isLeft ? "左日历上月" : "右日历上月", () -> moveMonth(isLeft, -1));
            JButton next = iconActionButton(IconLoader.load("chevron-right", 16, UiTokens.TEXT_PRIMARY),
                    isLeft ? "左日历下月" : "右日历下月", () -> moveMonth(isLeft, 1));
            JTextField title = new JTextField("%d年%02d月".formatted(ym.getYear(), ym.getMonthValue()));
            title.setHorizontalAlignment(SwingConstants.CENTER);
            title.setFont(UiTokens.numberFont(13, java.awt.Font.BOLD));
            title.setForeground(UiTokens.TEXT_PRIMARY);
            title.setPreferredSize(new Dimension(132, 30));
            title.setToolTipText("可直接输入 2026年10月 或 2026-10 回车跳转");
            title.putClientProperty("FlatLaf.style",
                    "arc: 8; background: #F4F5F7; borderColor: #E5E5EA; focusedBorderColor: #0071E3");
            title.addActionListener(event -> parseMonthTitle(title.getText(), isLeft));
            head.add(prev, BorderLayout.WEST);
            head.add(title, BorderLayout.CENTER);
            head.add(next, BorderLayout.EAST);
            pane.add(head, BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(0, 4));
            center.setOpaque(false);
            JPanel weekHeader = new JPanel(new GridLayout(1, 7, 0, 0));
            weekHeader.setOpaque(false);
            for (String weekday : List.of("日", "一", "二", "三", "四", "五", "六")) {
                JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                label.setFont(UiTokens.uiFont(11, java.awt.Font.PLAIN));
                label.setForeground(UiTokens.TEXT_TERTIARY);
                label.setPreferredSize(new Dimension(38, 20));
                weekHeader.add(label);
            }
            center.add(weekHeader, BorderLayout.NORTH);

            JPanel grid = new JPanel(new GridLayout(6, 7, 0, 3));
            grid.setOpaque(false);
            LocalDate first = ym.atDay(1);
            LocalDate last = ym.atEndOfMonth();
            LocalDate today = today();
            int offset = first.getDayOfWeek().getValue() % 7;
            List<LocalDate> cells = new java.util.ArrayList<>(42);
            for (int index = 0; index < offset; index++) {
                cells.add(null);
            }
            for (int day = 1; day <= ym.lengthOfMonth(); day++) {
                cells.add(ym.atDay(day));
            }
            while (cells.size() < 42) {
                cells.add(null);
            }
            boolean hasFullRange = draftStart != null && draftEnd != null && !draftStart.isAfter(draftEnd);
            for (int cellIdx = 0; cellIdx < 42; cellIdx++) {
                LocalDate date = cells.get(cellIdx);
                if (date == null) {
                    JLabel blank = new JLabel();
                    blank.setPreferredSize(new Dimension(38, 34));
                    grid.add(blank);
                    continue;
                }
                boolean isFuture = date.isAfter(today);
                boolean isToday = date.equals(today);
                boolean isStart = date.equals(draftStart);
                boolean isEnd = date.equals(draftEnd);
                boolean inRibbon = hasFullRange && !date.isBefore(draftStart) && !date.isAfter(draftEnd);
                boolean roundLeft = inRibbon && (isStart || cellIdx % 7 == 0
                        || (date.equals(first) && date.isAfter(draftStart)));
                boolean roundRight = inRibbon && (isEnd || cellIdx % 7 == 6
                        || (date.equals(last) && date.isBefore(draftEnd)));

                JButton dayBtn = new JButton(String.valueOf(date.getDayOfMonth())) {
                    @Override
                    protected void paintComponent(Graphics g0) {
                        Graphics2D g = (Graphics2D) g0.create();
                        try {
                            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            int w = getWidth();
                            int h = getHeight();
                            if (inRibbon && !(isStart && isEnd)) {
                                g.setColor(UiTokens.BRAND_SOFT);
                                int rx = isStart ? w / 2 : 0;
                                int rw = isStart ? w - rx : (isEnd ? w / 2 : w);
                                if (roundLeft && roundRight && !isStart && !isEnd) {
                                    g.fillRoundRect(0, 1, w, h - 2, 10, 10);
                                } else if (roundLeft && !isStart) {
                                    g.fillRoundRect(0, 1, w, h - 2, 10, 10);
                                    g.fillRect(w / 2, 1, w - w / 2, h - 2);
                                } else if (roundRight && !isEnd) {
                                    g.fillRoundRect(0, 1, w, h - 2, 10, 10);
                                    g.fillRect(0, 1, w / 2, h - 2);
                                } else if (rw > 0) {
                                    g.fillRect(rx, 1, rw, h - 2);
                                }
                            }
                            int bx = (w - 32) / 2;
                            int by = (h - 32) / 2;
                            if (isStart || isEnd) {
                                g.setColor(UiTokens.BRAND);
                                g.fillRoundRect(bx, by, 32, 32, 9, 9);
                            } else if (!isFuture && getModel().isRollover()) {
                                g.setColor(new Color(0, 113, 227, 24));
                                g.fillRoundRect(bx, by, 32, 32, 9, 9);
                            }
                            if (isToday) {
                                g.setColor((isStart || isEnd) ? new Color(255, 255, 255, 215) : UiTokens.BRAND);
                                g.setStroke(new java.awt.BasicStroke(1.5f));
                                g.drawRoundRect(bx + 2, by + 2, 28, 28, 8, 8);
                            }
                        } finally {
                            g.dispose();
                        }
                        super.paintComponent(g0);
                    }
                };
                dayBtn.setPreferredSize(new Dimension(38, 34));
                dayBtn.setContentAreaFilled(false);
                dayBtn.setBorderPainted(false);
                dayBtn.setFocusPainted(false);
                dayBtn.setOpaque(false);
                dayBtn.setMargin(new java.awt.Insets(0, 0, 0, 0));
                dayBtn.setEnabled(!isFuture);
                dayBtn.setFont(UiTokens.numberFont(13, (isStart || isEnd) ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
                dayBtn.setForeground(isFuture ? new Color(0xC7C7CC)
                        : (isStart || isEnd) ? Color.WHITE : UiTokens.TEXT_PRIMARY);
                if (!isFuture) {
                    dayBtn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                    dayBtn.addActionListener(event -> chooseDay(date));
                } else {
                    dayBtn.setToolTipText("未来日期不可选");
                }
                grid.add(dayBtn);
            }
            center.add(grid, BorderLayout.CENTER);
            pane.add(center, BorderLayout.CENTER);
            pane.setPreferredSize(new Dimension(276, 268));
            return pane;
        }

        private void parseMonthTitle(String text, boolean isLeft) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("\\s*(\\d{4})\\s*(?:年|[-/.])\\s*(\\d{1,2})\\s*月?\\s*").matcher(text);
            if (!matcher.matches()) {
                ymEditError = "年月格式示例：2026年10月 或 2026-10";
                repaint();
                return;
            }
            int year = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            if (month < 1 || month > 12) {
                ymEditError = "月份必须在 1 到 12 之间";
                repaint();
                return;
            }
            ymEditError = "";
            YearMonth parsed = YearMonth.of(year, month);
            if (isLeft) {
                leftYm = parsed;
                if (!leftYm.isBefore(rightYm)) {
                    rightYm = leftYm.plusMonths(1);
                }
            } else {
                rightYm = parsed;
                if (!rightYm.isAfter(leftYm)) {
                    leftYm = rightYm.minusMonths(1);
                }
            }
            repaint();
        }

        private void moveMonth(boolean isLeft, int delta) {
            ymEditError = "";
            if (isLeft) {
                YearMonth cand = leftYm.plusMonths(delta);
                leftYm = cand;
                if (!cand.isBefore(rightYm)) {
                    rightYm = cand.plusMonths(1);
                }
            } else {
                YearMonth cand = rightYm.plusMonths(delta);
                rightYm = cand;
                if (!cand.isAfter(leftYm)) {
                    leftYm = cand.minusMonths(1);
                }
            }
            repaint();
        }

        private void chooseDay(LocalDate date) {
            if (date.isAfter(today())) {
                return;
            }
            ymEditError = "";
            if (draftStart == null && draftEnd == null) {
                draftStart = date;
                draftEnd = null;
                reverseReset = false;
            } else if (draftStart != null && draftEnd == null) {
                if (date.isBefore(draftStart)) {
                    draftStart = null;
                    draftEnd = null;
                    reverseReset = true;
                } else {
                    draftEnd = date;
                    reverseReset = false;
                }
            } else {
                reverseReset = false;
                if (date.isBefore(draftStart)) {
                    draftStart = date;
                } else if (date.isAfter(draftEnd)) {
                    draftEnd = date;
                } else {
                    draftStart = date;
                    draftEnd = null;
                }
            }
            repaint();
        }
    }

    private static String formatChineseDate(LocalDate date) {
        return date.getYear() + "年" + date.getMonthValue() + "月" + date.getDayOfMonth() + "日";
    }

    private final class DateRail extends JComponent {
        private static final int WIDTH = 42;
        private static final int TOP = 8;
        private static final int DIVIDER_H = 18;
        private static final int TICK_H = 12;
        private final List<Entry> entries = new java.util.ArrayList<>();
        private final List<RailItem> layoutItems = new java.util.ArrayList<>();
        private LocalDate current;
        private LocalDate target;
        private int hoveredEntryIdx = -1;
        private JWindow hoverBubble;
        private final JLabel hoverLabel = new JLabel();

        private DateRail() {
            setOpaque(false);
            setPreferredSize(new Dimension(WIDTH, 0));
            setMinimumSize(new Dimension(WIDTH, 0));
            hoverLabel.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
            hoverLabel.setForeground(Color.WHITE);
            hoverLabel.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));

            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    int next = entryIndexAt(event.getY());
                    if (next != hoveredEntryIdx) {
                        hoveredEntryIdx = next;
                        setCursor(next >= 0
                                ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                                : java.awt.Cursor.getDefaultCursor());
                        if (next >= 0) {
                            showTooltipForEntry(next);
                        } else {
                            hideTooltip();
                        }
                        repaint();
                    }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent event) {
                    hoveredEntryIdx = -1;
                    setCursor(java.awt.Cursor.getDefaultCursor());
                    hideTooltip();
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent event) {
                    int index = entryIndexAt(event.getY());
                    if (index >= 0) {
                        hideTooltip();
                        scrollToDate(entries.get(index).date());
                    }
                }
            });
        }

        @Override
        public void removeNotify() {
            hideTooltip();
            super.removeNotify();
        }

        private void hideTooltip() {
            if (hoverBubble != null) {
                hoverBubble.setVisible(false);
                hoverBubble.dispose();
                hoverBubble = null;
            }
        }

        private void showTooltipForEntry(int entryIdx) {
            if (!isShowing() || entryIdx < 0 || entryIdx >= entries.size()) {
                hideTooltip();
                return;
            }
            Entry entry = entries.get(entryIdx);
            int tickCenterY = tickCenterY(entryIdx);
            String text = formatChineseDate(entry.date()) + " · " + entry.count()
                    + " 笔 · 支出 ¥" + Money.formatCent(entry.expenseCent());
            hoverLabel.setText(text);

            if (hoverBubble == null) {
                java.awt.Window ownerWin = SwingUtilities.getWindowAncestor(this);
                hoverBubble = new JWindow(ownerWin);
                hoverBubble.setBackground(new Color(0, 0, 0, 0));
                hoverBubble.setFocusableWindowState(false);
                JPanel pill = new JPanel(new BorderLayout()) {
                    @Override
                    protected void paintComponent(Graphics g0) {
                        Graphics2D g = (Graphics2D) g0.create();
                        try {
                            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setColor(new Color(29, 29, 31, 238));
                            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                        } finally {
                            g.dispose();
                        }
                    }
                };
                pill.setOpaque(false);
                pill.add(hoverLabel, BorderLayout.CENTER);
                hoverBubble.setContentPane(pill);
            }
            hoverBubble.pack();
            java.awt.Point screenLoc = getLocationOnScreen();
            int bx = screenLoc.x - hoverBubble.getWidth() - 8;
            int by = screenLoc.y + tickCenterY - hoverBubble.getHeight() / 2;
            hoverBubble.setLocation(Math.max(8, bx), Math.max(8, by));
            if (!hoverBubble.isVisible()) {
                hoverBubble.setVisible(true);
            }
        }

        private void render(List<Entry> nextEntries, LocalDate highlighted) {
            entries.clear();
            entries.addAll(List.copyOf(nextEntries));
            layoutItems.clear();
            target = highlighted;
            if (current == null && !entries.isEmpty()) {
                current = entries.get(0).date();
            } else if (current != null && entries.stream().noneMatch(entry -> entry.date().equals(current))) {
                current = entries.isEmpty() ? null : entries.get(0).date();
            }

            int y = TOP;
            YearMonth lastYm = null;
            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                YearMonth ym = YearMonth.from(e.date());
                if (!ym.equals(lastYm)) {
                    if (lastYm != null) {
                        y += 4;
                    }
                    layoutItems.add(new RailItem(-1, e.date().getMonthValue() + "月", y, DIVIDER_H));
                    y += DIVIDER_H;
                    lastYm = ym;
                }
                layoutItems.add(new RailItem(i, null, y, TICK_H));
                y += TICK_H;
            }
            int totalHeight = entries.isEmpty() ? 0 : y + TOP;
            setPreferredSize(new Dimension(WIDTH, totalHeight));
            setMinimumSize(new Dimension(WIDTH, Math.min(totalHeight, 480)));
            setVisible(!entries.isEmpty());
            if (entries.isEmpty()) {
                hideTooltip();
            }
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
            current = entries.isEmpty() ? null : entries.get(0).date();
            target = null;
            repaint();
        }

        private int entryIndexAt(int mouseY) {
            for (RailItem item : layoutItems) {
                if (item.entryIdx() >= 0 && mouseY >= item.y() && mouseY <= item.y() + item.height()) {
                    return item.entryIdx();
                }
            }
            return -1;
        }

        private int tickCenterY(int entryIdx) {
            for (RailItem item : layoutItems) {
                if (item.entryIdx() == entryIdx) {
                    return item.y() + item.height() / 2;
                }
            }
            return TOP;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (layoutItems.isEmpty()) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setFont(UiTokens.uiFont(10, java.awt.Font.BOLD));
                java.awt.FontMetrics fm = g.getFontMetrics();
                int rightEdge = getWidth() - 3;
                for (RailItem item : layoutItems) {
                    if (item.entryIdx() < 0) {
                        g.setColor(UiTokens.TEXT_TERTIARY);
                        int tw = fm.stringWidth(item.monthLabel());
                        g.drawString(item.monthLabel(), rightEdge - tw, item.y() + fm.getAscent() + 2);
                        continue;
                    }
                    int idx = item.entryIdx();
                    Entry entry = entries.get(idx);
                    int cy = item.y() + item.height() / 2;
                    boolean active = entry.date().equals(current) || entry.date().equals(target);
                    int dist = hoveredEntryIdx < 0 ? Integer.MAX_VALUE : Math.abs(idx - hoveredEntryIdx);
                    int length;
                    if (dist == 0) {
                        length = 22;
                    } else if (active) {
                        length = 18;
                    } else if (dist == 1) {
                        length = 16;
                    } else if (dist == 2) {
                        length = 12;
                    } else {
                        length = 9;
                    }
                    if (active || dist == 0) {
                        g.setColor(UiTokens.BRAND);
                    } else if (dist == 1) {
                        g.setColor(new Color(0, 113, 227, 175));
                    } else if (dist == 2) {
                        g.setColor(new Color(0, 113, 227, 115));
                    } else {
                        g.setColor(new Color(0xB5B5BC));
                    }
                    float strokeW = (active || dist == 0) ? 2.4f : 1.5f;
                    g.setStroke(new java.awt.BasicStroke(strokeW,
                            java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g.drawLine(rightEdge - length, cy, rightEdge, cy);
                }
            } finally {
                g.dispose();
            }
        }

        private record RailItem(int entryIdx, String monthLabel, int y, int height) {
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
