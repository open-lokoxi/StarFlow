package com.starflow.ui.metadata;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.application.metadata.ReferenceBillView;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.domain.validation.Money;
import com.starflow.ui.UiState;

/**
 * 失效引用专用清理页。单笔即时提交，多笔批量一次提交；页面只构建引用命令，
 * 不直接修改账单快照。批量上限由 UpdateBillReferencesCommand 再次校验。
 */
public final class ReferenceCleanupView extends JPanel {
    private final Supplier<AppSnapshot> snapshotSource;
    private final MetadataUsageService usageService;
    private final BillService billService;
    private final ExecutorService executor;
    private final DefaultListModel<ReferenceBillView> listModel = new DefaultListModel<>();
    private final JList<ReferenceBillView> billList = new JList<>(listModel);
    private final JComboBox<Category> categoryBox = new JComboBox<>();
    private final JComboBox<Tag> tagBox = new JComboBox<>();
    private final JComboBox<Category> singleCategoryBox = new JComboBox<>();
    private final JLabel status = new JLabel("选择一笔或多笔受影响账单后，确认替代分类和标签。");
    private final JButton refreshButton = new JButton("刷新");
    private final JButton singleButton = new JButton("清理所选单笔");
    private final JButton batchButton = new JButton("批量清理（最多500）");
    private DisabledReferenceReport report = new DisabledReferenceReport(List.of(), Set.of(), Set.of());
    private UiState state = UiState.EMPTY;
    private boolean busy;
    private Runnable operationFinished = () -> { };
    private Runnable completedAction = () -> { };

    public ReferenceCleanupView(Supplier<AppSnapshot> snapshotSource,
                                MetadataUsageService usageService, BillService billService) {
        this(snapshotSource, usageService, billService,
                Executors.newSingleThreadExecutor(task -> {
                    Thread thread = new Thread(task, "starflow-reference-cleanup");
                    thread.setDaemon(true);
                    return thread;
                }));
    }

    ReferenceCleanupView(Supplier<AppSnapshot> snapshotSource, MetadataUsageService usageService,
                         BillService billService, ExecutorService executor) {
        super(new BorderLayout(0, 10));
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.usageService = usageService;
        this.billService = billService;
        this.executor = Objects.requireNonNull(executor, "executor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        billList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        billList.setCellRenderer((list, value, index, selected, focus) -> new JLabel(
                value.occurredAt().toLocalDate() + "  " + value.type() + "  "
                        + Money.formatCent(value.amountCent()) + "  " + value.merchantOrPurpose(),
                SwingConstants.LEFT));

        add(header(), BorderLayout.NORTH);
        add(new JScrollPane(billList), BorderLayout.CENTER);
        add(controls(), BorderLayout.SOUTH);
        refreshButton.addActionListener(event -> refreshReport());
        singleButton.addActionListener(event -> submitSelected(false));
        batchButton.addActionListener(event -> submitSelected(true));
        billList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                refreshReplacementChoices();
            }
        });
        refreshReport();
    }

    public UiState state() {
        requireEventDispatchThread();
        return state;
    }

    public DisabledReferenceReport report() {
        requireEventDispatchThread();
        return report;
    }

    public void setCompletedAction(Runnable action) {
        completedAction = Objects.requireNonNull(action, "action");
    }

    public boolean hasPendingWrite() {
        requireEventDispatchThread();
        return busy;
    }

    public void setOperationFinishedAction(Runnable action) {
        operationFinished = Objects.requireNonNull(action, "action");
    }

    public boolean requestClose() {
        requireEventDispatchThread();
        if (busy) {
            status.setText("引用修改仍在保存；完成前不能关闭清理页。");
            return false;
        }
        return true;
    }

    public void refreshReport() {
        requireEventDispatchThread();
        if (usageService == null) {
            report = new DisabledReferenceReport(List.of(), Set.of(), Set.of());
            listModel.clear();
            state = UiState.ERROR;
            status.setText("失效引用检查服务尚未接入；不能自动猜测需要清理的账单。");
            updateAvailability();
            return;
        }
        try {
            DisabledReferenceReport loaded = usageService.disabledReferenceReport();
            report = loaded == null
                    ? new DisabledReferenceReport(List.of(), Set.of(), Set.of()) : loaded;
        } catch (RuntimeException exception) {
            report = new DisabledReferenceReport(List.of(), Set.of(), Set.of());
            listModel.clear();
            refreshReplacementChoices();
            state = UiState.ERROR;
            status.setText("读取失效引用失败：" + exception.getMessage());
            updateAvailability();
            return;
        }
        listModel.clear();
        report.bills().forEach(listModel::addElement);
        state = report.isEmpty() ? UiState.EMPTY : UiState.READY;
        status.setText(report.isEmpty()
                ? "当前没有失效引用。"
                : "受影响账单 " + report.affectedBillCount() + " 笔；停用分类 "
                        + report.disabledCategoryCount() + " 个，停用标签 "
                        + report.disabledTagCount() + " 个。");
        refreshReplacementChoices();
        updateAvailability();
    }

    public void dispose() {
        executor.shutdownNow();
    }

    private JPanel header() {
        JPanel header = new JPanel(new BorderLayout());
        JLabel title = new JLabel("失效引用清理");
        title.setFont(title.getFont().deriveFont(title.getFont().getSize2D() + 8));
        header.add(title, BorderLayout.WEST);
        header.add(refreshButton, BorderLayout.EAST);
        return header;
    }

    private JPanel controls() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel choices = new JPanel(new GridLayout(0, 2, 8, 4));
        choices.add(new JLabel("替代分类（未选时仅保留仍启用的原分类）"));
        choices.add(categoryBox);
        choices.add(new JLabel("补充标签（可选）"));
        choices.add(tagBox);
        choices.add(new JLabel("单笔替代分类"));
        choices.add(singleCategoryBox);
        panel.add(choices, BorderLayout.CENTER);
        JPanel actions = new JPanel(new BorderLayout());
        actions.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(singleButton);
        buttons.add(batchButton);
        actions.add(buttons, BorderLayout.EAST);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private void refreshReplacementChoices() {
        AppSnapshot snapshot = snapshotSource.get();
        List<ReferenceBillView> selected = billList.getSelectedValuesList();
        Set<BillType> types = new LinkedHashSet<>();
        selected.forEach(bill -> types.add(bill.type()));
        List<Category> categories = snapshot == null ? List.of()
                : snapshot.data().categories().stream()
                .filter(Category::enabled)
                .filter(category -> types.isEmpty()
                        || types.stream().allMatch(category.scope()::supports))
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .toList();
        replaceCategories(categoryBox, categories);
        replaceCategories(singleCategoryBox, categories);
        List<Tag> tags = snapshot == null ? List.of()
                : snapshot.data().tags().stream()
                .filter(Tag::enabled)
                .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                .toList();
        Tag selectedTag = (Tag) tagBox.getSelectedItem();
        tagBox.removeAllItems();
        tagBox.addItem(null);
        for (Tag tag : tags) {
            tagBox.addItem(tag);
        }
        if (selectedTag != null) {
            for (int index = 0; index < tagBox.getItemCount(); index++) {
                Tag candidate = tagBox.getItemAt(index);
                if (candidate != null && selectedTag.id().equals(candidate.id())) {
                    tagBox.setSelectedIndex(index);
                    break;
                }
            }
        }
    }

    private static void replaceCategories(JComboBox<Category> box, List<Category> categories) {
        UUID selectedId = box.getSelectedItem() == null
                ? null : ((Category) box.getSelectedItem()).id();
        box.removeAllItems();
        box.setRenderer((list, value, index, selected, focus) -> new JLabel(value == null
                ? "保留当前分类（要求仍启用）"
                : value.name() + "（" + value.scope() + "）"));
        box.addItem(null);
        for (Category category : categories) {
            box.addItem(category);
        }
        if (selectedId != null) {
            for (int index = 0; index < box.getItemCount(); index++) {
                if (box.getItemAt(index).id().equals(selectedId)) {
                    box.setSelectedIndex(index);
                    return;
                }
            }
        } else {
            box.setSelectedIndex(0);
        }
    }

    void submitSelected(boolean batch) {
        requireEventDispatchThread();
        if (busy) {
            return;
        }
        if (billService == null) {
            status.setText("账单服务尚未接入；清理命令未提交。");
            return;
        }
        List<ReferenceBillView> selected = billList.getSelectedValuesList();
        if (selected.isEmpty()) {
            status.setText("请先选择需要清理的账单。");
            return;
        }
        if (!batch && selected.size() != 1) {
            status.setText("单笔清理必须只选择一笔账单。");
            return;
        }
        if (batch && selected.size() > UpdateBillReferencesCommand.MAX_ENTRIES) {
            status.setText("单批最多清理 " + UpdateBillReferencesCommand.MAX_ENTRIES + " 笔。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        UpdateBillReferencesCommand command;
        try {
            command = buildCommand(selected, snapshot, batch ? categoryBox : singleCategoryBox);
        } catch (IllegalArgumentException exception) {
            status.setText(exception.getMessage());
            return;
        }
        busy = true;
        state = UiState.BUSY;
        status.setText(batch ? "正在批量提交引用修改……" : "正在提交单笔引用修改……");
        updateAvailability();
        try {
            executor.execute(() -> {
                Result<CommandSuccess<Void>> result;
                try {
                    result = billService.updateReferences(command);
                    if (result == null) {
                        result = Result.Failure.of(ErrorCode.INTERNAL_ERROR,
                                "引用修改服务未返回结果。");
                    }
                } catch (RuntimeException exception) {
                    result = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                            "引用修改异常；页面选择已保留。", List.of(), null, null, exception);
                }
                Result<CommandSuccess<Void>> finalResult = result;
                SwingUtilities.invokeLater(() -> applyResult(finalResult));
            });
        } catch (RejectedExecutionException exception) {
            busy = false;
            state = UiState.ERROR;
            status.setText("引用修改任务无法启动。");
            updateAvailability();
            operationFinished.run();
        }
    }

    int rowCountForTest() {
        return listModel.size();
    }

    void selectRowsForTest(int... rows) {
        billList.clearSelection();
        for (int row : rows) {
            billList.addSelectionInterval(row, row);
        }
    }

    void chooseTagForTest(UUID tagId) {
        tagBox.setSelectedItem(null);
        if (tagId == null) {
            return;
        }
        for (int index = 0; index < tagBox.getItemCount(); index++) {
            Tag tag = tagBox.getItemAt(index);
            if (tag != null && tag.id().equals(tagId)) {
                tagBox.setSelectedIndex(index);
                return;
            }
        }
    }

    String statusTextForTest() {
        return status.getText();
    }

    boolean isBusyForTest() {
        return busy;
    }

    private UpdateBillReferencesCommand buildCommand(List<ReferenceBillView> selected,
                                                      AppSnapshot snapshot,
                                                      JComboBox<Category> categoryChoice) {
        Category chosenCategory = (Category) categoryChoice.getSelectedItem();
        Tag chosenTag = (Tag) tagBox.getSelectedItem();
        List<UpdateBillReferencesCommand.Entry> entries = new ArrayList<>();
        for (ReferenceBillView bill : selected) {
            UUID categoryId = chosenCategory == null ? bill.categoryId() : chosenCategory.id();
            Category category = snapshot.categoriesById().get(categoryId);
            if (category == null || !category.enabled() || !category.scope().supports(bill.type())) {
                throw new IllegalArgumentException("账单“" + bill.merchantOrPurpose()
                        + "”需要选择启用且类型兼容的替代分类。");
            }
            LinkedHashSet<UUID> tags = new LinkedHashSet<>(bill.tagIds());
            tags.removeAll(report.disabledTagIds());
            if (chosenTag != null) {
                tags.add(chosenTag.id());
            }
            if (tags.size() > com.starflow.domain.model.Bill.MAX_TAGS) {
                throw new IllegalArgumentException("清理后标签不能超过 "
                        + com.starflow.domain.model.Bill.MAX_TAGS + " 个。");
            }
            entries.add(new UpdateBillReferencesCommand.Entry(bill.billId(), categoryId,
                    List.copyOf(tags)));
        }
        return new UpdateBillReferencesCommand(snapshot.revision(), entries);
    }

    private void applyResult(Result<CommandSuccess<Void>> result) {
        requireEventDispatchThread();
        busy = false;
        if (result instanceof Result.Success<?> success) {
            String message = "引用修改已提交。";
            if (success.value() instanceof CommandSuccess<?> commandSuccess
                    && !commandSuccess.warnings().isEmpty()) {
                message += " 有 " + commandSuccess.warnings().size() + " 个通知警告。";
            }
            refreshReport();
            status.setText(message);
            completedAction.run();
        } else {
            Result.Failure<?> failure = (Result.Failure<?>) result;
            switch (failure.code()) {
                case STALE_SNAPSHOT -> {
                    refreshReport();
                    status.setText("快照已变化；请按最新数据重新确认，系统不会自动重放修改。");
                }
                case BUSY -> status.setText("另一项修改正在保存；当前选择已保留，请稍后重试。");
                case STORAGE_WRITE_FAILED -> status.setText(
                        "账本写入失败；当前选择已保留，请检查数据目录后重试。");
                default -> status.setText(failure.message());
            }
            if (failure.code() != ErrorCode.STALE_SNAPSHOT) {
                state = UiState.ERROR;
            }
        }
        updateAvailability();
        operationFinished.run();
    }

    private void updateAvailability() {
        boolean enabled = !busy && billService != null && !report.isEmpty();
        refreshButton.setEnabled(!busy && usageService != null);
        singleButton.setEnabled(enabled);
        batchButton.setEnabled(enabled);
        categoryBox.setEnabled(enabled);
        singleCategoryBox.setEnabled(enabled);
        tagBox.setEnabled(enabled);
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("失效引用清理页必须在 EDT 上创建和更新。");
        }
    }
}
