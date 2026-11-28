package com.starflow.ui.metadata;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Callable;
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
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.metadata.CategoryUsage;
import com.starflow.application.metadata.CreateCategoryCommand;
import com.starflow.application.metadata.CreateTagCommand;
import com.starflow.application.metadata.DeleteCategoryCommand;
import com.starflow.application.metadata.DeleteTagCommand;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.application.metadata.ReferenceBillView;
import com.starflow.application.metadata.SetCategoryEnabledCommand;
import com.starflow.application.metadata.SetDefaultCategoriesCommand;
import com.starflow.application.metadata.SetTagEnabledCommand;
import com.starflow.application.metadata.TagUsage;
import com.starflow.application.metadata.UpdateCategoryCommand;
import com.starflow.application.metadata.UpdateTagCommand;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.ui.UiState;

/**
 * ENTRY_SETTINGS 二级页：分类与标签的新增、改名、启停、删除和默认分类设置。
 * 页面永不直接构造 AppData；所有写入均经 MetadataService。
 */
public final class MetadataSettingsView extends JPanel {
    private final Supplier<AppSnapshot> snapshotSource;
    private final MetadataService service;
    private final MetadataUsageService usageService;
    private final ExecutorService executor;
    private final DefaultListModel<Category> categoryModel = new DefaultListModel<>();
    private final DefaultListModel<Tag> tagModel = new DefaultListModel<>();
    private final JList<Category> categoryList = new JList<>(categoryModel);
    private final JList<Tag> tagList = new JList<>(tagModel);
    private final JLabel status = new JLabel("管理分类与标签；删除或停用前会检查引用。");
    private final JButton backButton = new JButton("返回");
    private final JButton createCategoryButton = new JButton("新增分类");
    private final JButton renameCategoryButton = new JButton("改名/改范围");
    private final JButton toggleCategoryButton = new JButton("启停");
    private final JButton deleteCategoryButton = new JButton("删除");
    private final JButton createTagButton = new JButton("新增标签");
    private final JButton renameTagButton = new JButton("改名");
    private final JButton toggleTagButton = new JButton("启停");
    private final JButton deleteTagButton = new JButton("删除");
    private final JButton defaultsButton = new JButton("默认分类");
    private Runnable backAction = () -> { };
    private Runnable operationFinished = () -> { };
    private UiState state = UiState.EMPTY;
    private boolean busy;

    public MetadataSettingsView(Supplier<AppSnapshot> snapshotSource, MetadataService service,
                                MetadataUsageService usageService, Runnable backAction) {
        this(snapshotSource, service, usageService, backAction, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-metadata-background");
            thread.setDaemon(true);
            return thread;
        }));
    }

    MetadataSettingsView(Supplier<AppSnapshot> snapshotSource, MetadataService service,
                         MetadataUsageService usageService, Runnable backAction,
                         ExecutorService executor) {
        super(new BorderLayout(0, 12));
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.service = service;
        this.usageService = usageService;
        this.executor = Objects.requireNonNull(executor, "executor");
        this.backAction = Objects.requireNonNull(backAction, "backAction");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        JPanel header = new JPanel(new BorderLayout());
        JLabel title = new JLabel("分类与标签管理");
        title.setFont(title.getFont().deriveFont(title.getFont().getSize2D() + 8));
        header.add(title, BorderLayout.WEST);
        backButton.addActionListener(event -> this.backAction.run());
        header.add(backButton, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        add(sections(), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);

        wireActions();
        categoryList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tagList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        categoryList.setCellRenderer((list, value, index, selected, focus) ->
                new JLabel(value.name() + (value.enabled() ? "" : "（已停用）"), SwingConstants.LEFT));
        tagList.setCellRenderer((list, value, index, selected, focus) ->
                new JLabel(value.name() + (value.enabled() ? "" : "（已停用）"), SwingConstants.LEFT));
        refresh();
    }

    public UiState state() {
        requireEventDispatchThread();
        return state;
    }

    public void setBackAction(Runnable action) {
        backAction = Objects.requireNonNull(action, "action");
    }

    public void refresh() {
        requireEventDispatchThread();
        AppSnapshot snapshot = snapshotSource.get();
        categoryModel.clear();
        tagModel.clear();
        if (snapshot == null) {
            state = UiState.EMPTY;
            updateAvailability();
            return;
        }
        snapshot.data().categories().stream()
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .forEach(categoryModel::addElement);
        snapshot.data().tags().stream()
                .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                .forEach(tagModel::addElement);
        state = categoryModel.isEmpty() && tagModel.isEmpty() ? UiState.EMPTY : UiState.READY;
        updateAvailability();
    }

    public void dispose() {
        executor.shutdownNow();
    }

    public boolean hasPendingWrite() {
        requireEventDispatchThread();
        return busy;
    }

    public void setOperationFinishedAction(Runnable action) {
        operationFinished = Objects.requireNonNull(action, "action");
    }

    List<String> categoryNamesForTest() {
        return java.util.stream.IntStream.range(0, categoryModel.size())
                .mapToObj(index -> categoryModel.get(index).name())
                .toList();
    }

    List<String> tagNamesForTest() {
        return java.util.stream.IntStream.range(0, tagModel.size())
                .mapToObj(index -> tagModel.get(index).name())
                .toList();
    }

    String statusTextForTest() {
        return status.getText();
    }

    UUID defaultCategoryIdForTest(BillType type) {
        AppSnapshot snapshot = snapshotSource.get();
        return defaultCategoryId(snapshot, type);
    }

    UUID preferredReplacementIdForTest(Category deleted, BillType type) {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return null;
        }
        UUID defaultId = defaultCategoryId(snapshot, type);
        if (defaultId == null) {
            return null;
        }
        return replacementChoices(snapshot, deleted, type).stream()
                .map(Category::id)
                .filter(defaultId::equals)
                .findFirst()
                .orElse(null);
    }

    JPanel referencePanelForTest(String heading, List<ReferenceBillView> bills) {
        requireEventDispatchThread();
        return referencePanel(heading, bills);
    }

    void toggleSelectedCategoryForTest() {
        requireEventDispatchThread();
        toggleCategory();
    }

    private JPanel sections() {
        JPanel categories = section("分类", categoryList,
                createCategoryButton, renameCategoryButton, toggleCategoryButton,
                deleteCategoryButton, defaultsButton);
        JPanel tags = section("标签", tagList,
                createTagButton, renameTagButton, toggleTagButton, deleteTagButton);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, categories, tags);
        split.setResizeWeight(0.5);
        split.setBorder(BorderFactory.createEmptyBorder());
        JPanel holder = new JPanel(new BorderLayout());
        holder.add(split, BorderLayout.CENTER);
        return holder;
    }

    private static JPanel section(String title, JList<?> list, JButton... buttons) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        for (JButton button : buttons) {
            actions.add(button);
        }
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel statusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(status, BorderLayout.CENTER);
        return panel;
    }

    private void wireActions() {
        createCategoryButton.addActionListener(event -> createCategory());
        renameCategoryButton.addActionListener(event -> updateCategory());
        toggleCategoryButton.addActionListener(event -> toggleCategory());
        deleteCategoryButton.addActionListener(event -> deleteCategory());
        createTagButton.addActionListener(event -> createTag());
        renameTagButton.addActionListener(event -> updateTag());
        toggleTagButton.addActionListener(event -> toggleTag());
        deleteTagButton.addActionListener(event -> deleteTag());
        defaultsButton.addActionListener(event -> setDefaults());
    }

    private void createCategory() {
        CategoryForm form = promptCategoryForm("新增分类", "", CategoryScope.EXPENSE, "#777777");
        if (form == null) {
            return;
        }
        submitCategoryCreation(form);
    }

    void submitCategoryCreationForTest(String name, CategoryScope scope, String colorHex) {
        requireEventDispatchThread();
        submitCategoryCreation(new CategoryForm(name, scope, colorHex));
    }

    private void submitCategoryCreation(CategoryForm form) {
        try {
            CreateCategoryCommand command = new CreateCategoryCommand(
                    form.name(), form.scope(), null, form.colorHex(), true);
            execute("正在新增分类……",
                    () -> service.createCategory(command),
                    "分类已新增。");
        } catch (IllegalArgumentException exception) {
            showInputError("分类输入无效", exception);
        }
    }

    private void updateCategory() {
        Category category = categoryList.getSelectedValue();
        if (category == null) {
            status.setText("请先选择要修改的分类。");
            return;
        }
        CategoryForm form = promptCategoryForm("修改分类", category.name(), category.scope(),
                category.colorHex());
        if (form == null) {
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        try {
            UpdateCategoryCommand command = new UpdateCategoryCommand(category.id(),
                    snapshot.revision(), form.name(), form.scope(), category.iconKey(),
                    form.colorHex());
            execute("正在保存分类修改……",
                    () -> service.updateCategory(command),
                    "分类已更新；历史账单会自动显示新名称。");
        } catch (IllegalArgumentException exception) {
            showInputError("分类输入无效", exception);
        }
    }

    private void toggleCategory() {
        Category category = categoryList.getSelectedValue();
        if (category == null) {
            status.setText("请先选择要启停的分类。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        if (category.enabled() && isDefaultCategory(category.id(), snapshot)) {
            status.setText("该分类是默认收入或支出分类，不能停用；请先调整默认分类。");
            return;
        }
        execute("正在更新分类启停状态……",
                () -> service.setCategoryEnabled(new SetCategoryEnabledCommand(category.id(),
                        snapshot.revision(), !category.enabled())),
                category.enabled() ? "分类已停用；历史引用保留。" : "分类已启用。");
    }

    private void deleteCategory() {
        Category category = categoryList.getSelectedValue();
        if (category == null) {
            status.setText("请先选择要删除的分类。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null || usageService == null) {
            status.setText("引用检查服务尚未接入，不能安全删除分类。");
            return;
        }
        CategoryUsage usage;
        try {
            usage = usageService.categoryUsage(category.id());
        } catch (RuntimeException exception) {
            status.setText("读取分类引用失败：" + exception.getMessage());
            return;
        }
        if (usage == null) {
            status.setText("分类引用摘要不可用，已取消删除。");
            return;
        }
        if (usage.referencedAsDefaultIncome() || usage.referencedAsDefaultExpense()) {
            status.setText("该分类仍是默认分类；请先调整默认分类再删除。");
            return;
        }
        DeleteCategoryCommand command = confirmCategoryDeletion(category, usage, snapshot);
        if (command == null) {
            return;
        }
        execute("正在迁移引用并删除分类……", () -> service.deleteCategory(command),
                "分类已删除；受影响账单已迁移到替代分类。");
    }

    private DeleteCategoryCommand confirmCategoryDeletion(Category category, CategoryUsage usage,
                                                           AppSnapshot snapshot) {
        boolean needsIncome = usage.bills().stream()
                .anyMatch(bill -> bill.type() == BillType.INCOME);
        boolean needsExpense = usage.bills().stream()
                .anyMatch(bill -> bill.type() == BillType.EXPENSE);
        List<Category> incomeChoices = replacementChoices(snapshot, category, BillType.INCOME);
        List<Category> expenseChoices = replacementChoices(snapshot, category, BillType.EXPENSE);
        if ((needsIncome && incomeChoices.isEmpty()) || (needsExpense && expenseChoices.isEmpty())) {
            status.setText("没有启用且类型兼容的替代分类；请先创建替代分类。");
            return null;
        }

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(referencePanel("删除分类“" + category.name() + "”", usage.bills()),
                BorderLayout.NORTH);

        JComboBox<Category> incomeBox = combo(incomeChoices);
        JComboBox<Category> expenseBox = combo(expenseChoices);
        selectById(incomeBox, defaultCategoryId(snapshot, BillType.INCOME));
        selectById(expenseBox, defaultCategoryId(snapshot, BillType.EXPENSE));
        JPanel choices = new JPanel(new GridLayout(0, 2, 8, 4));
        if (needsIncome) {
            choices.add(new JLabel("收入账单替代分类"));
            choices.add(incomeBox);
        }
        if (needsExpense) {
            choices.add(new JLabel("支出账单替代分类"));
            choices.add(expenseBox);
        }
        if (needsIncome || needsExpense) {
            panel.add(choices, BorderLayout.CENTER);
        }
        int choice = JOptionPane.showConfirmDialog(this, panel, "确认删除分类",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return null;
        }
        Category income = needsIncome ? (Category) incomeBox.getSelectedItem() : null;
        Category expense = needsExpense ? (Category) expenseBox.getSelectedItem() : null;
        if ((needsIncome && income == null) || (needsExpense && expense == null)) {
            status.setText("请选择所有必需的替代分类。");
            return null;
        }
        return new DeleteCategoryCommand(category.id(), snapshot.revision(), true,
                income == null ? null : income.id(), expense == null ? null : expense.id());
    }

    private void createTag() {
        ColorForm form = promptTagForm("新增标签", "", "#65846A");
        if (form == null) {
            return;
        }
        submitTagCreation(form);
    }

    void submitTagCreationForTest(String name, String colorHex) {
        requireEventDispatchThread();
        submitTagCreation(new ColorForm(name, colorHex));
    }

    private void submitTagCreation(ColorForm form) {
        try {
            CreateTagCommand command = new CreateTagCommand(form.name(), form.colorHex(), true);
            execute("正在新增标签……",
                    () -> service.createTag(command),
                    "标签已新增。");
        } catch (IllegalArgumentException exception) {
            showInputError("标签输入无效", exception);
        }
    }

    private void updateTag() {
        Tag tag = tagList.getSelectedValue();
        if (tag == null) {
            status.setText("请先选择要修改的标签。");
            return;
        }
        ColorForm form = promptTagForm("修改标签", tag.name(), tag.colorHex());
        if (form == null) {
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        try {
            UpdateTagCommand command = new UpdateTagCommand(tag.id(), snapshot.revision(),
                    form.name(), form.colorHex());
            execute("正在保存标签修改……",
                    () -> service.updateTag(command),
                    "标签已更新；历史账单会自动显示新名称。");
        } catch (IllegalArgumentException exception) {
            showInputError("标签输入无效", exception);
        }
    }

    private void toggleTag() {
        Tag tag = tagList.getSelectedValue();
        if (tag == null) {
            status.setText("请先选择要启停的标签。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        execute("正在更新标签启停状态……",
                () -> service.setTagEnabled(new SetTagEnabledCommand(tag.id(),
                        snapshot.revision(), !tag.enabled())),
                tag.enabled() ? "标签已停用；历史引用保留。" : "标签已启用。");
    }

    private void deleteTag() {
        Tag tag = tagList.getSelectedValue();
        if (tag == null) {
            status.setText("请先选择要删除的标签。");
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null || usageService == null) {
            status.setText("引用检查服务尚未接入，不能安全删除标签。");
            return;
        }
        TagUsage usage;
        try {
            usage = usageService.tagUsage(tag.id());
        } catch (RuntimeException exception) {
            status.setText("读取标签引用失败：" + exception.getMessage());
            return;
        }
        if (usage == null) {
            status.setText("标签引用摘要不可用，已取消删除。");
            return;
        }
        JPanel summary = referencePanel(
                "删除标签“" + tag.name() + "”（将原子清除引用）", usage.bills());
        int choice = JOptionPane.showConfirmDialog(this, summary, "确认删除标签",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        execute("正在清除标签引用并删除……",
                () -> service.deleteTag(new DeleteTagCommand(tag.id(), snapshot.revision(), true)),
                "标签已删除；引用已原子清除。");
    }

    private void setDefaults() {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return;
        }
        List<Category> incomeChoices = snapshot.data().categories().stream()
                .filter(Category::enabled)
                .filter(category -> category.scope().supports(BillType.INCOME))
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .toList();
        List<Category> expenseChoices = snapshot.data().categories().stream()
                .filter(Category::enabled)
                .filter(category -> category.scope().supports(BillType.EXPENSE))
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .toList();
        if (incomeChoices.isEmpty() || expenseChoices.isEmpty()) {
            status.setText("默认收入/支出分类都必须是启用且兼容的分类。");
            return;
        }
        JComboBox<Category> incomeBox = combo(incomeChoices);
        JComboBox<Category> expenseBox = combo(expenseChoices);
        UUID incomeDefaultId = defaultCategoryId(snapshot, BillType.INCOME);
        UUID expenseDefaultId = defaultCategoryId(snapshot, BillType.EXPENSE);
        selectById(incomeBox, incomeDefaultId);
        selectById(expenseBox, expenseDefaultId);
        if (incomeDefaultId == null || expenseDefaultId == null) {
            status.setText("当前默认分类无法从引用摘要读取；请确认本次选择。");
        }
        JPanel panel = new JPanel(new GridLayout(0, 2, 8, 4));
        panel.add(new JLabel("默认收入分类"));
        panel.add(incomeBox);
        panel.add(new JLabel("默认支出分类"));
        panel.add(expenseBox);
        int choice = JOptionPane.showConfirmDialog(this, panel, "设置默认分类",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        Category income = (Category) incomeBox.getSelectedItem();
        Category expense = (Category) expenseBox.getSelectedItem();
        if (income == null || expense == null) {
            return;
        }
        execute("正在保存默认分类……",
                () -> service.setDefaultCategories(new SetDefaultCategoriesCommand(
                        snapshot.revision(), income.id(), expense.id())),
                "默认分类已保存。");
    }

    private void execute(String pendingMessage, Callable<Result<?>> operation, String successMessage) {
        if (service == null) {
            status.setText("元数据服务尚未接入；当前页面为只读骨架。");
            return;
        }
        if (busy) {
            return;
        }
        busy = true;
        state = UiState.BUSY;
        status.setText(pendingMessage);
        updateAvailability();
        try {
            executor.execute(() -> {
                Result<?> result;
                try {
                    result = operation.call();
                    if (result == null) {
                        result = Result.Failure.of(ErrorCode.INTERNAL_ERROR, "元数据服务未返回结果。");
                    }
                } catch (Exception exception) {
                    result = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                            "元数据操作异常；数据未刷新。", List.of(), null, null, exception);
                }
                Result<?> finalResult = result;
                SwingUtilities.invokeLater(() -> applyResult(finalResult, successMessage));
            });
        } catch (RejectedExecutionException exception) {
            busy = false;
            state = UiState.ERROR;
            status.setText("元数据任务无法启动；未进行修改。");
            updateAvailability();
            operationFinished.run();
        }
    }

    private void applyResult(Result<?> result, String successMessage) {
        requireEventDispatchThread();
        busy = false;
        if (result instanceof Result.Success<?> success) {
            refresh();
            String message = successMessage;
            if (success.value() instanceof CommandSuccess<?> commandSuccess
                    && !commandSuccess.warnings().isEmpty()) {
                message += " 有 " + commandSuccess.warnings().size() + " 个通知警告。";
            }
            status.setText(message);
        } else {
            Result.Failure<?> failure = (Result.Failure<?>) result;
            if (failure.code() == ErrorCode.STALE_SNAPSHOT) {
                refresh();
                status.setText("数据已刷新；请重新确认后再次操作，系统不会自动重放。");
            } else {
                state = UiState.ERROR;
                status.setText(failure.message());
            }
        }
        updateAvailability();
        operationFinished.run();
    }

    private void showInputError(String prefix, IllegalArgumentException exception) {
        state = UiState.ERROR;
        status.setText(prefix + "：" + exception.getMessage());
        updateAvailability();
    }

    private void updateAvailability() {
        boolean enabled = !busy && service != null;
        createCategoryButton.setEnabled(enabled);
        renameCategoryButton.setEnabled(enabled);
        toggleCategoryButton.setEnabled(enabled);
        deleteCategoryButton.setEnabled(enabled && usageService != null);
        createTagButton.setEnabled(enabled);
        renameTagButton.setEnabled(enabled);
        toggleTagButton.setEnabled(enabled);
        deleteTagButton.setEnabled(enabled && usageService != null);
        defaultsButton.setEnabled(enabled);
        backButton.setEnabled(true);
        if (service == null && !busy) {
            status.setText("元数据服务尚未接入；分类和标签按当前快照只读显示。");
        }
    }

    private CategoryForm promptCategoryForm(String title, String name, CategoryScope scope,
                                            String colorHex) {
        JTextField nameField = new JTextField(name, 18);
        JComboBox<CategoryScope> scopeBox = new JComboBox<>(CategoryScope.values());
        scopeBox.setSelectedItem(scope);
        JTextField colorField = new JTextField(colorHex, 12);
        JPanel panel = new JPanel(new GridLayout(0, 2, 8, 6));
        panel.add(new JLabel("名称"));
        panel.add(nameField);
        panel.add(new JLabel("收支范围"));
        panel.add(scopeBox);
        panel.add(new JLabel("颜色（#RRGGBB）"));
        panel.add(colorField);
        int choice = JOptionPane.showConfirmDialog(this, panel, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return null;
        }
        return new CategoryForm(nameField.getText(), (CategoryScope) scopeBox.getSelectedItem(),
                colorField.getText());
    }

    private ColorForm promptTagForm(String title, String name, String colorHex) {
        JTextField nameField = new JTextField(name, 18);
        JTextField colorField = new JTextField(colorHex, 12);
        JPanel panel = new JPanel(new GridLayout(0, 2, 8, 6));
        panel.add(new JLabel("名称"));
        panel.add(nameField);
        panel.add(new JLabel("颜色（#RRGGBB）"));
        panel.add(colorField);
        int choice = JOptionPane.showConfirmDialog(this, panel, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return null;
        }
        return new ColorForm(nameField.getText(), colorField.getText());
    }

    private static List<Category> replacementChoices(AppSnapshot snapshot, Category deleted,
                                                     BillType type) {
        return snapshot.data().categories().stream()
                .filter(Category::enabled)
                .filter(category -> !category.id().equals(deleted.id()))
                .filter(category -> category.scope().supports(type))
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .toList();
    }

    private static JComboBox<Category> combo(List<Category> categories) {
        JComboBox<Category> box = new JComboBox<>(categories.toArray(Category[]::new));
        box.setRenderer((list, value, index, selected, focus) -> new JLabel(value == null
                ? "" : value.name() + "（" + value.scope() + "）"));
        return box;
    }

    private static void selectById(JComboBox<Category> box, UUID categoryId) {
        if (categoryId == null) {
            return;
        }
        for (int index = 0; index < box.getItemCount(); index++) {
            if (box.getItemAt(index).id().equals(categoryId)) {
                box.setSelectedIndex(index);
                return;
            }
        }
    }

    private UUID defaultCategoryId(AppSnapshot snapshot, BillType type) {
        if (snapshot == null || usageService == null) {
            return null;
        }
        for (Category category : snapshot.data().categories()) {
            CategoryUsage usage;
            try {
                usage = usageService.categoryUsage(category.id());
            } catch (RuntimeException exception) {
                continue;
            }
            if (usage == null) {
                continue;
            }
            boolean referenced = type == BillType.INCOME
                    ? usage.referencedAsDefaultIncome()
                    : usage.referencedAsDefaultExpense();
            if (referenced) {
                return category.id();
            }
        }
        return null;
    }

    private boolean isDefaultCategory(UUID categoryId, AppSnapshot snapshot) {
        return Objects.equals(categoryId, defaultCategoryId(snapshot, BillType.INCOME))
                || Objects.equals(categoryId, defaultCategoryId(snapshot, BillType.EXPENSE));
    }

    private static JPanel referencePanel(String heading, List<ReferenceBillView> bills) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JTextArea summary = new JTextArea(heading + "\n受影响账单：" + bills.size() + " 笔");
        summary.setEditable(false);
        summary.setOpaque(false);
        panel.add(summary, BorderLayout.NORTH);

        if (!bills.isEmpty()) {
            DefaultListModel<String> model = new DefaultListModel<>();
            bills.forEach(bill -> model.addElement(referenceBillLabel(bill)));
            JList<String> list = new JList<>(model);
            list.setVisibleRowCount(Math.min(10, bills.size()));
            JScrollPane scroll = new JScrollPane(list);
            scroll.setVisible(false);
            JToggleButton toggle = new JToggleButton("展开账单清单");
            toggle.addActionListener(event -> {
                boolean expanded = toggle.isSelected();
                scroll.setVisible(expanded);
                toggle.setText(expanded ? "收起账单清单" : "展开账单清单");
                panel.revalidate();
                panel.repaint();
                java.awt.Window window = SwingUtilities.getWindowAncestor(panel);
                if (window != null) {
                    window.pack();
                }
            });
            JPanel listPanel = new JPanel(new BorderLayout(0, 4));
            listPanel.add(toggle, BorderLayout.NORTH);
            listPanel.add(scroll, BorderLayout.CENTER);
            panel.add(listPanel, BorderLayout.CENTER);
        }
        return panel;
    }

    private static String referenceBillLabel(ReferenceBillView bill) {
        StringBuilder label = new StringBuilder()
                .append(bill.occurredAt().toLocalDate()).append("  ")
                .append(bill.type()).append("  ")
                .append(com.starflow.domain.validation.Money.formatCent(bill.amountCent()))
                .append("  ").append(bill.merchantOrPurpose())
                .append("  ").append(bill.categoryName());
        if (!bill.tagNames().isEmpty()) {
            label.append("  标签：").append(String.join("、", bill.tagNames()));
        }
        return label.toString();
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("分类与标签页必须在 EDT 上创建和更新。");
        }
    }

    private record CategoryForm(String name, CategoryScope scope, String colorHex) {
    }

    private record ColorForm(String name, String colorHex) {
    }
}
