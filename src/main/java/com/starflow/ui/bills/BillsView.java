package com.starflow.ui.bills;

import java.awt.BorderLayout;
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
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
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
import com.starflow.application.metadata.ReferenceBillView;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.domain.validation.Money;
import com.starflow.ui.UiState;
import com.starflow.ui.navigation.PageId;
import com.starflow.ui.navigation.ReturnContext;

/**
 * BILLS 页面外壳。周期、筛选和表格事件先就位；真实查询、排序、分桶与金额
 * 汇总仍等待 C 的 QueryService/StatisticsView，本页不从原始账单另算一套金额。
 */
public final class BillsView extends JPanel {
    private final Supplier<AppSnapshot> snapshotSource;
    private final BillService billService;
    private final ExecutorService executor;
    private final Consumer<Bill> editAction;
    private final DefaultListModel<Tag> tagFilterModel = new DefaultListModel<>();
    private final JList<Tag> tagFilterList = new JList<>(tagFilterModel);
    private final JComboBox<ViewMode> periodMode = new JComboBox<>(ViewMode.values());
    private final JTextField anchorDate = new JTextField(10);
    private final JComboBox<TypeFilter> typeFilter = new JComboBox<>(TypeFilter.values());
    private final JComboBox<CategoryFilter> categoryFilter = new JComboBox<>();
    private final JTextField keywordFilter = new JTextField(14);
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"时间", "类型", "金额", "分类", "标签", "用途", "支付方式", "备注"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable billTable = new JTable(tableModel);
    private final JLabel periodSummary = new JLabel("当前周期汇总：等待 C 的 QueryService。");
    private final JLabel selectionTotal = new JLabel("选中范围合计：等待查询服务。");
    private final JLabel emptyState = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel("账单页外壳已就位；真实列表和统计等待查询服务。");
    private final JButton editButton = new JButton("编辑");
    private final JButton deleteButton = new JButton("删除");
    private final JButton refreshButton = new JButton("刷新");
    private final JButton clearFiltersButton = new JButton("清除筛选");
    private UiState state = UiState.EMPTY;
    private boolean busy;
    private Runnable operationFinished = () -> { };
    private List<Bill> visibleBills = List.of();
    private ReturnContext<BillsPageState> pendingReturnContext;

    public BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
                     Consumer<Bill> editAction) {
        this(snapshotSource, billService, editAction, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-bills-background");
            thread.setDaemon(true);
            return thread;
        }));
    }

    BillsView(Supplier<AppSnapshot> snapshotSource, BillService billService,
              Consumer<Bill> editAction, ExecutorService executor) {
        super(new BorderLayout(0, 10));
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.billService = billService;
        this.editAction = Objects.requireNonNull(editAction, "editAction");
        this.executor = Objects.requireNonNull(executor, "executor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        tagFilterList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tagFilterList.setVisibleRowCount(4);
        billTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        add(header(), BorderLayout.NORTH);
        add(body(), BorderLayout.CENTER);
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
        TypeFilter selectedType = (TypeFilter) typeFilter.getSelectedItem();
        CategoryFilter selectedCategory = (CategoryFilter) categoryFilter.getSelectedItem();
        return new BillsPageState((ViewMode) periodMode.getSelectedItem(),
                parseAnchorDateOrToday(), selectedType == null ? null : selectedType.type(),
                selectedCategory == null ? null : selectedCategory.categoryId(),
                tagFilterList.getSelectedValuesList().stream().map(Tag::id).toList(),
                keywordFilter.getText(), billTable.getSelectedRow());
    }

    public void restoreState(BillsPageState pageState) {
        requireEventDispatchThread();
        if (pageState == null) {
            return;
        }
        periodMode.setSelectedItem(pageState.periodMode());
        anchorDate.setText(pageState.anchorDate().toString());
        typeFilter.setSelectedItem(TypeFilter.from(pageState.typeFilter()));
        refreshFilterOptions();
        selectCategory(pageState.categoryFilter());
        tagFilterList.clearSelection();
        Set<UUID> tagIds = new LinkedHashSet<>(pageState.tagIds());
        for (int index = 0; index < tagFilterModel.size(); index++) {
            if (tagIds.contains(tagFilterModel.get(index).id())) {
                tagFilterList.addSelectionInterval(index, index);
            }
        }
        keywordFilter.setText(pageState.keyword());
        if (pageState.selectedRow() >= 0 && pageState.selectedRow() < billTable.getRowCount()) {
            billTable.setRowSelectionInterval(pageState.selectedRow(), pageState.selectedRow());
            billTable.scrollRectToVisible(billTable.getCellRect(pageState.selectedRow(), 0, true));
        }
    }

    public void refresh() {
        requireEventDispatchThread();
        AppSnapshot snapshot = snapshotSource.get();
        tableModel.setRowCount(0);
        visibleBills = snapshot == null ? List.of() : snapshot.data().bills();
        refreshFilterOptions();
        if (snapshot == null || visibleBills.isEmpty()) {
            state = UiState.EMPTY;
            emptyState.setText(hasActiveFilters()
                    ? "筛选后无结果；可清除筛选或去记一笔。"
                    : "当前周期无账单；可去记一笔。");
            updateAvailability();
            return;
        }
        for (Bill bill : visibleBills) {
            Category category = snapshot.categoriesById().get(bill.categoryId());
            List<String> tagNames = bill.tagIds().stream()
                    .map(snapshot.tagsById()::get)
                    .filter(Objects::nonNull)
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                    .map(Tag::name)
                    .toList();
            tableModel.addRow(new Object[]{
                    occurredAtLabel(bill),
                    bill.type(), Money.formatCent(bill.amountCent()),
                    category == null ? "" : category.name(), String.join("、", tagNames),
                    bill.merchantOrPurpose(), paymentLabel(bill.paymentMethod()), bill.note()
            });
        }
        state = UiState.READY;
        emptyState.setText("");
        updateAvailability();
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
        JPanel header = new JPanel(new BorderLayout(0, 4));
        JLabel title = new JLabel("账单详细");
        title.setFont(title.getFont().deriveFont(title.getFont().getSize2D() + 8));
        header.add(title, BorderLayout.NORTH);
        JPanel summaries = new JPanel(new GridLayout(2, 1, 0, 2));
        summaries.add(periodSummary);
        summaries.add(selectionTotal);
        header.add(summaries, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(refreshButton);
        actions.add(editButton);
        actions.add(deleteButton);
        header.add(actions, BorderLayout.EAST);
        return header;
    }

    private JPanel body() {
        JPanel filters = new JPanel(new GridLayout(0, 2, 6, 4));
        filters.setBorder(BorderFactory.createTitledBorder("周期与公共筛选"));
        filters.add(new JLabel("周期"));
        filters.add(periodMode);
        filters.add(new JLabel("锚点日期"));
        filters.add(anchorDate);
        filters.add(new JLabel("类型"));
        filters.add(typeFilter);
        filters.add(new JLabel("分类"));
        filters.add(categoryFilter);
        filters.add(new JLabel("关键词"));
        filters.add(keywordFilter);
        filters.add(new JLabel("多标签"));
        filters.add(new JScrollPane(tagFilterList));
        filters.add(clearFiltersButton);
        filters.add(new JLabel());

        JPanel listPanel = new JPanel(new BorderLayout());
        listPanel.add(new JScrollPane(billTable), BorderLayout.CENTER);
        listPanel.add(emptyState, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, filters, listPanel);
        split.setResizeWeight(0.25);
        split.setBorder(BorderFactory.createEmptyBorder());
        JPanel body = new JPanel(new BorderLayout());
        body.add(split, BorderLayout.CENTER);
        return body;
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
        periodMode.addActionListener(event -> filtersChanged());
        typeFilter.addActionListener(event -> filtersChanged());
        categoryFilter.addActionListener(event -> filtersChanged());
        keywordFilter.addActionListener(event -> filtersChanged());
        tagFilterList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                filtersChanged();
            }
        });
        billTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                selectionTotal.setText(billTable.getSelectedRow() >= 0
                        ? "选中范围合计：等待查询服务（不在 UI 本地计算）"
                        : "选中范围合计：等待查询服务");
                updateAvailability();
            }
        });
    }

    private void filtersChanged() {
        requireEventDispatchThread();
        billTable.clearSelection();
        selectionTotal.setText("选中范围合计：等待查询服务");
        status.setText("筛选条件已更新；真实查询等待 C 的 QueryService 接入。");
        updateAvailability();
    }

    private void clearFilters() {
        typeFilter.setSelectedItem(TypeFilter.ALL);
        if (categoryFilter.getItemCount() > 0) {
            categoryFilter.setSelectedIndex(0);
        }
        tagFilterList.clearSelection();
        keywordFilter.setText("");
        billTable.clearSelection();
        selectionTotal.setText("选中范围合计：等待查询服务");
        status.setText("已清除公共筛选。");
        updateAvailability();
    }

    private void editSelected() {
        Bill bill = selectedBill();
        if (bill == null) {
            status.setText("请先选择一笔账单。");
            return;
        }
        captureReturnContext();
        editAction.accept(bill);
    }

    private void deleteSelectedWithConfirmation() {
        Bill bill = selectedBill();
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
            String message = "账单已删除；等待 DataChanged 刷新图表。";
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
        UUID selectedCategory = categoryFilter.getSelectedItem() == null
                ? null : ((CategoryFilter) categoryFilter.getSelectedItem()).categoryId();
        categoryFilter.removeAllItems();
        categoryFilter.addItem(new CategoryFilter(null, "全部"));
        if (snapshot != null) {
            snapshot.data().categories().stream()
                    .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                    .forEach(category -> categoryFilter.addItem(
                            new CategoryFilter(category.id(), category.name())));
        }
        selectCategory(selectedCategory);

        List<UUID> selectedTags = tagFilterList.getSelectedValuesList().stream()
                .map(Tag::id)
                .toList();
        tagFilterList.clearSelection();
        tagFilterModel.clear();
        if (snapshot != null) {
            snapshot.data().tags().stream()
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                    .forEach(tagFilterModel::addElement);
        }
        if (!selectedTags.isEmpty()) {
            for (int index = 0; index < tagFilterModel.size(); index++) {
                if (selectedTags.contains(tagFilterModel.get(index).id())) {
                    tagFilterList.addSelectionInterval(index, index);
                }
            }
        }
    }

    private void selectCategory(UUID categoryId) {
        if (categoryId == null) {
            categoryFilter.setSelectedIndex(categoryFilter.getItemCount() > 0 ? 0 : -1);
            return;
        }
        for (int index = 0; index < categoryFilter.getItemCount(); index++) {
            CategoryFilter item = categoryFilter.getItemAt(index);
            if (categoryId.equals(item.categoryId())) {
                categoryFilter.setSelectedIndex(index);
                return;
            }
        }
    }

    private boolean hasActiveFilters() {
        return typeFilter.getSelectedItem() != TypeFilter.ALL
                || categoryFilter.getSelectedItem() instanceof CategoryFilter item
                        && item.categoryId() != null
                || !tagFilterList.getSelectedValuesList().isEmpty()
                || !keywordFilter.getText().isBlank();
    }

    private boolean matchesCurrentFilter(Bill bill) {
        TypeFilter selectedType = (TypeFilter) typeFilter.getSelectedItem();
        if (selectedType != null && selectedType.type() != null
                && selectedType.type() != bill.type()) {
            return false;
        }
        CategoryFilter selectedCategory = (CategoryFilter) categoryFilter.getSelectedItem();
        if (selectedCategory != null && selectedCategory.categoryId() != null
                && !selectedCategory.categoryId().equals(bill.categoryId())) {
            return false;
        }
        for (Tag tag : tagFilterList.getSelectedValuesList()) {
            if (!bill.tagIds().contains(tag.id())) {
                return false;
            }
        }
        String keyword = keywordFilter.getText().strip().toLowerCase(Locale.ROOT);
        if (!keyword.isEmpty()) {
            AppSnapshot snapshot = snapshotSource.get();
            Category category = snapshot == null ? null
                    : snapshot.categoriesById().get(bill.categoryId());
            StringBuilder haystack = new StringBuilder(bill.merchantOrPurpose())
                    .append(' ').append(bill.note());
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
            if (!haystack.toString().toLowerCase(Locale.ROOT).contains(keyword)) {
                return false;
            }
        }
        return true;
    }

    private Bill selectedBill() {
        int row = billTable.getSelectedRow();
        if (row < 0 || row >= visibleBills.size()) {
            return null;
        }
        return visibleBills.get(row);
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
        editButton.setEnabled(enabled && selectedBill() != null);
        deleteButton.setEnabled(enabled && billService != null && selectedBill() != null);
        periodMode.setEnabled(enabled);
        anchorDate.setEnabled(enabled);
        typeFilter.setEnabled(enabled);
        categoryFilter.setEnabled(enabled);
        tagFilterList.setEnabled(enabled);
        keywordFilter.setEnabled(enabled);
    }

    private static String occurredAtLabel(Bill bill) {
        LocalDate date = bill.occurredAt().toLocalDate();
        return bill.timePrecision() == TimePrecision.DATE
                ? date.toString()
                : date + " " + bill.occurredAt().toLocalTime();
    }

    private static String paymentLabel(PaymentMethod paymentMethod) {
        return paymentMethod == null ? "" : paymentMethod.name();
    }

    public record BillsPageState(ViewMode periodMode, LocalDate anchorDate, BillType typeFilter,
                                 UUID categoryFilter, List<UUID> tagIds, String keyword,
                                 int selectedRow) {
        public BillsPageState {
            Objects.requireNonNull(periodMode, "periodMode");
            Objects.requireNonNull(anchorDate, "anchorDate");
            tagIds = tagIds == null ? List.of() : List.copyOf(tagIds);
            keyword = keyword == null ? "" : keyword;
        }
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

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("账单页必须在 EDT 上创建和更新。");
        }
    }
}
