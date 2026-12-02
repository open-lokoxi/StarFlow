package com.starflow.ui.entry;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Dimension;
import java.awt.Insets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;

/**
 * 记一笔 / 编辑账单页面。
 *
 * <p>新增流程独占 {@code draft.json}；编辑流程从不读写草稿。页面只负责收集输入、
 * 调用 {@link EntryPresenter} 和解释结果，不直接修改快照或绕过账单服务。
 */
public final class EntryView extends JPanel {
    private static final String DRAFT_NOT_SAVED_MESSAGE = "当前草稿仍在页面中，尚未写入账本。";
    private static final String SERVICE_UNAVAILABLE_MESSAGE = "账单服务尚未接入；当前输入仍保留在页面中。";
    private static final System.Logger LOGGER = System.getLogger(EntryView.class.getName());

    private final Clock clock;
    private final Supplier<AppSnapshot> snapshotSource;
    private final EntryPresenter presenter;
    private final EntryDraftService draftService;
    private final ExecutorService backgroundExecutor;

    private final JLabel amountError = errorLabel();
    private final JLabel dateError = errorLabel();
    private final JLabel timeError = errorLabel();
    private final JLabel purposeError = errorLabel();
    private final JLabel noteError = errorLabel();
    private final JLabel categoryError = errorLabel();
    private final JLabel tagError = errorLabel();
    private final JLabel status = new JLabel(DRAFT_NOT_SAVED_MESSAGE);

    private final JLabel currencySymbol = new JLabel("¥");
    private final JTextField amountField = new JTextField();
    private final JTextField dateField = new JTextField();
    private final JTextField timeField = new JTextField();
    private final JTextField purposeField = new JTextField();
    private final JCheckBox expenseType = createSegmentCheck("支出", true);
    private final JCheckBox incomeType = createSegmentCheck("收入", false);
    private final JComboBox<CategoryChoice> categoryBox = new JComboBox<>();
    private final JPanel tagPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
    private final Map<UUID, JCheckBox> tagChecks = new LinkedHashMap<>();
    private final JComboBox<PaymentChoice> paymentBox = new JComboBox<>();
    private final JPanel paymentButtonsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private final List<JButton> paymentButtons = new ArrayList<>();
    private final JTextArea noteArea = new JTextArea(4, 30);
    private final JTextField aiInput = new JTextField();
    private final JButton parseAiButton = new JButton("解析");
    private final JLabel aiResultLabel = new JLabel(
            "交互演示，当前未接入真实模型。请直接使用下方表单录入。");
    private JPanel aiResultPanel;
    private final com.starflow.ui.component.EntryOverviewPanel overviewPanel;
    private final com.starflow.ui.component.ToastManager toast = new com.starflow.ui.component.ToastManager();

    private final JLabel titleLabel = new JLabel("记一笔");
    private final JLabel subtitleLabel = new JLabel("金额、日期和用途为必填；分类与支付方式按当前数据快照选择。");
    private final JButton saveButton;
    private final JButton validateButton = new JButton("检查草稿");
    private final JButton retryCleanupButton = new JButton("重试清理已提交草稿");
    private final JButton manageMetadataButton = new JButton("管理分类和标签");

    private EntryMode mode = EntryMode.NEW;
    private UUID submissionId = UUID.randomUUID();
    private UUID editingBillId;
    private UUID editingOriginalCategoryId;
    private long editingBaseRevision;
    private UUID selectedCategoryId;
    private PaymentMethod selectedPaymentMethod;
    private UUID baselineCategoryId;
    private PaymentMethod baselinePaymentMethod;
    private String savedDate = "";
    private BillType savedType = BillType.EXPENSE;
    private EditBaseline editBaseline;
    private boolean persistedDraftPresent;
    private boolean draftLoadFailed;
    private boolean cleanupPending;
    private boolean needsReconfirmation;
    private volatile boolean busy;
    private volatile boolean submitting;
    private boolean updatingType;
    private Runnable operationFinished = () -> { };
    private Runnable manageMetadataAction;
    private Consumer<Bill> entrySavedAction = ignored -> { };
    private Consumer<Bill> editSavedAction = ignored -> { };
    private Runnable snapshotRefreshAction = () -> { };

    public EntryView(Clock clock) {
        this(clock, () -> null, null, null);
    }

    public EntryView(Clock clock, EntryPresenter presenter, EntryDraftService draftService) {
        this(clock, () -> null, presenter, draftService);
    }

    public EntryView(Clock clock, Supplier<AppSnapshot> snapshotSource,
                     EntryPresenter presenter, EntryDraftService draftService) {
        this(clock, snapshotSource, presenter, draftService, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-entry-background");
            thread.setDaemon(true);
            return thread;
        }));
    }

    EntryView(Clock clock, Supplier<AppSnapshot> snapshotSource, EntryPresenter presenter,
              EntryDraftService draftService, ExecutorService backgroundExecutor) {
        super(new BorderLayout(0, 14));
        overviewPanel = new com.starflow.ui.component.EntryOverviewPanel();
        this.clock = Objects.requireNonNull(clock, "clock");
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.presenter = presenter;
        this.draftService = draftService;
        this.backgroundExecutor = Objects.requireNonNull(backgroundExecutor, "backgroundExecutor");
        requireEventDispatchThread();
        setBackground(com.starflow.ui.theme.UiTokens.APP_BG);
        setBorder(BorderFactory.createEmptyBorder(
                com.starflow.ui.theme.UiTokens.PAGE_PADDING,
                com.starflow.ui.theme.UiTokens.PAGE_PADDING,
                com.starflow.ui.theme.UiTokens.PAGE_PADDING,
                com.starflow.ui.theme.UiTokens.PAGE_PADDING));
        saveButton = createSaveButton();
        validateButton.addActionListener(event -> validateDraftInView());
        retryCleanupButton.setEnabled(false);
        retryCleanupButton.addActionListener(event -> retryCommittedDraftCleanup());
        manageMetadataButton.setEnabled(false);
        manageMetadataButton.setToolTipText("进入分类与标签管理；返回时保留当前表单。");
        manageMetadataButton.addActionListener(event -> {
            if (manageMetadataAction != null && !busy) {
                manageMetadataAction.run();
            }
        });
        expenseType.addActionListener(event -> typeSelectionChanged(expenseType, incomeType));
        incomeType.addActionListener(event -> typeSelectionChanged(incomeType, expenseType));
        categoryBox.addActionListener(event -> {
            if (updatingType) {
                return;
            }
            CategoryChoice choice = (CategoryChoice) categoryBox.getSelectedItem();
            selectedCategoryId = choice == null ? null : choice.category().id();
            categoryError.setText("");
        });
        paymentBox.addActionListener(event -> {
            PaymentChoice choice = (PaymentChoice) paymentBox.getSelectedItem();
            selectedPaymentMethod = choice == null ? null : choice.paymentMethod();
        });

        rebuildPaymentOptions();
        resetNewForm();
        JPanel center = new JPanel(new BorderLayout(24, 0));
        center.setOpaque(false);
        center.add(mainColumn(), BorderLayout.CENTER);
        JScrollPane side = new JScrollPane(overviewPanel);
        side.setPreferredSize(new Dimension(296, 0));
        side.setMinimumSize(new Dimension(280, 0));
        side.setBorder(BorderFactory.createEmptyBorder());
        side.setOpaque(false);
        side.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        side.getViewport().setOpaque(false);
        side.getViewport().setBackground(com.starflow.ui.theme.UiTokens.APP_BG);
        side.getVerticalScrollBar().setUnitIncrement(18);
        center.add(side, BorderLayout.EAST);
        add(center, BorderLayout.CENTER);
        aiInput.putClientProperty("JTextField.placeholderText",
                "用一句话记一笔，例如“午餐 36 元，微信支付”");
        aiInput.setToolTipText("AI 自然语言记账输入；当前版本仅展示入口，不伪造解析结果。");
        parseAiButton.addActionListener(event -> showAiUnavailable());
        aiResultLabel.setForeground(com.starflow.ui.theme.UiTokens.TEXT_TERTIARY);
        aiResultLabel.setFont(com.starflow.ui.theme.UiTokens.uiFont(12, java.awt.Font.PLAIN));
        updateControlAvailability();
    }

    public boolean hasDirtyDraft() {
        requireEventDispatchThread();
        if (mode == EntryMode.EDIT) {
            return editBaseline != null && !editBaseline.matches(snapshotContent());
        }
        return !amountField.getText().isBlank()
                || !timeField.getText().isBlank()
                || !dateField.getText().trim().equals(savedDate)
                || !purposeField.getText().isBlank()
                || currentType() != savedType
                || !Objects.equals(selectedCategoryId, baselineCategoryId)
                || !selectedTagIds().isEmpty()
                || selectedPaymentMethod != baselinePaymentMethod
                || !noteArea.getText().isBlank();
    }

    public boolean hasPendingDraft() {
        requireEventDispatchThread();
        return persistedDraftPresent || cleanupPending || hasDirtyDraft();
    }

    public boolean hasUnresolvedDraftCleanup() {
        requireEventDispatchThread();
        return cleanupPending;
    }

    public boolean isEditing() {
        requireEventDispatchThread();
        return mode == EntryMode.EDIT;
    }

    public boolean isBusy() {
        return busy;
    }

    public boolean isSubmitting() {
        return submitting;
    }

    boolean isSaveEnabled() {
        return saveButton.isEnabled();
    }

    public UUID submissionId() {
        requireEventDispatchThread();
        return submissionId;
    }

    public UUID selectedCategoryId() {
        requireEventDispatchThread();
        return selectedCategoryId;
    }

    public List<UUID> selectedTagIds() {
        requireEventDispatchThread();
        return tagChecks.entrySet().stream()
                .filter(entry -> entry.getValue().isSelected())
                .map(Map.Entry::getKey)
                .toList();
    }

    public PaymentMethod selectedPaymentMethod() {
        requireEventDispatchThread();
        return selectedPaymentMethod;
    }

    String statusTextForTest() {
        return status.getText();
    }

    public void selectCategory(UUID categoryId) {
        requireEventDispatchThread();
        setSelectedCategory(categoryId);
        categoryError.setText("");
    }

    public void setSelectedTags(Collection<UUID> tagIds) {
        requireEventDispatchThread();
        Set<UUID> requested = tagIds == null ? Set.of() : new LinkedHashSet<>(tagIds);
        int selectedCount = 0;
        for (var entry : tagChecks.entrySet()) {
            boolean select = requested.contains(entry.getKey()) && selectedCount < Bill.MAX_TAGS;
            entry.getValue().setSelected(select);
            if (select) {
                selectedCount++;
            }
        }
        if (requested.size() > Bill.MAX_TAGS) {
            tagError.setText("标签最多 10 个。");
            status.setText("标签最多 10 个；超出部分未选中。");
        }
        validateTagLimit();
    }

    public void selectPaymentMethod(PaymentMethod paymentMethod) {
        requireEventDispatchThread();
        setSelectedPayment(paymentMethod);
    }

    /** Starts a new-entry form. A new stable submission id is generated once per new flow. */
    public void startNewEntry() {
        requireEventDispatchThread();
        if (busy || submitting) {
            return;
        }
        mode = EntryMode.NEW;
        editingBillId = null;
        editingOriginalCategoryId = null;
        editingBaseRevision = 0;
        editBaseline = null;
        submissionId = UUID.randomUUID();
        persistedDraftPresent = false;
        draftLoadFailed = false;
        cleanupPending = false;
        resetNewForm();
        titleLabel.setText("记一笔");
        subtitleLabel.setText("金额、日期和用途为必填；分类与支付方式按当前数据快照选择。");
        status.setText(DRAFT_NOT_SAVED_MESSAGE);
        updateControlAvailability();
    }

    /** Loads an existing bill into EDIT state; this path never reads or writes draft.json. */
    public void startEditing(Bill bill, AppSnapshot snapshot) {
        requireEventDispatchThread();
        Objects.requireNonNull(bill, "bill");
        Objects.requireNonNull(snapshot, "snapshot");
        if (busy || submitting) {
            return;
        }
        mode = EntryMode.EDIT;
        editingBillId = bill.id();
        editingOriginalCategoryId = bill.categoryId();
        editingBaseRevision = snapshot.revision();
        submissionId = UUID.randomUUID();
        persistedDraftPresent = false;
        draftLoadFailed = false;
        cleanupPending = false;
        needsReconfirmation = false;

        amountField.setText(com.starflow.domain.validation.Money.formatCent(bill.amountCent()));
        amountField.setFont(com.starflow.ui.theme.UiTokens.numberFont(32, java.awt.Font.BOLD));
        dateField.setText(bill.occurredAt().toLocalDate().toString());
        timeField.setText(bill.timePrecision() == com.starflow.domain.enums.TimePrecision.SECOND
                ? bill.occurredAt().toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
                : "");
        purposeField.setText(bill.merchantOrPurpose());
        noteArea.setText(bill.note());
        setTypeWithoutPrompt(bill.type());
        selectedCategoryId = bill.categoryId();
        selectedPaymentMethod = bill.paymentMethod();
        rebuildCategoryOptions();
        rebuildTagOptions(bill.tagIds());
        rebuildPaymentOptions();
        setSelectedCategory(bill.categoryId());
        setSelectedPayment(bill.paymentMethod());
        setSelectedTags(bill.tagIds());
        savedDate = dateField.getText().trim();
        savedType = bill.type();
        baselineCategoryId = selectedCategoryId;
        baselinePaymentMethod = selectedPaymentMethod;
        editBaseline = snapshotContent();
        clearFieldErrors();
        titleLabel.setText("编辑账单");
        subtitleLabel.setText("编辑不会生成草稿；返回前若未保存修改，只会询问是否放弃。");
        status.setText("正在编辑已有账单；修改尚在页面中。");
        updateControlAvailability();
    }

    /** After a save succeeds the owning page can return to its source page. */
    public void abandonEditing() {
        requireEventDispatchThread();
        startNewEntry();
        loadPersistedDraft();
    }

    public void setManageMetadataAction(Runnable action) {
        manageMetadataAction = Objects.requireNonNull(action, "action");
        updateControlAvailability();
    }

    public void setEntrySavedAction(Consumer<Bill> action) {
        entrySavedAction = Objects.requireNonNull(action, "action");
    }

    public void setEditSavedAction(Consumer<Bill> action) {
        editSavedAction = Objects.requireNonNull(action, "action");
    }

    public void setSnapshotRefreshAction(Runnable action) {
        snapshotRefreshAction = Objects.requireNonNull(action, "action");
    }

    /**
     * Re-applies the current snapshot to selectors after DataChanged or a return from
     * ENTRY_SETTINGS. Other form fields are never cleared.
     */
    public void reconcileSelections() {
        requireEventDispatchThread();
        List<UUID> previousTagIds = selectedTagIds();
        rebuildCategoryOptions();
        rebuildTagOptions(previousTagIds);
        rebuildPaymentOptions();
        setSelectedCategory(selectedCategoryId);
        setSelectedPayment(selectedPaymentMethod);
        setSelectedTags(previousTagIds);
        boolean changed = removeInvalidSelections(previousTagIds);
        if (changed) {
            status.setText("原分类或标签已删除/停用；其他字段未清空，请重新确认失效选项。");
        }
        updateControlAvailability();
    }

    DraftSnapshot snapshotDraft() {
        requireEventDispatchThread();
        return new DraftSnapshot(submissionId, amountField.getText(), dateField.getText(),
                timeField.getText(), purposeField.getText(), currentType(), selectedCategoryId,
                selectedTagIds(), selectedPaymentMethod == null ? "" : selectedPaymentMethod.name(),
                noteArea.getText());
    }

    void restoreDraft(DraftSnapshot draft) {
        requireEventDispatchThread();
        Objects.requireNonNull(draft, "draft");
        mode = EntryMode.NEW;
        editingOriginalCategoryId = null;
        submissionId = draft.submissionId();
        amountField.setText(draft.amount());
        dateField.setText(draft.date());
        timeField.setText(draft.time());
        purposeField.setText(draft.purpose());
        noteArea.setText(draft.note());
        setTypeWithoutPrompt(draft.type());
        selectedCategoryId = draft.categoryId();
        selectedPaymentMethod = parsePaymentMethodOrNull(draft.paymentMethod());
        rebuildCategoryOptions();
        rebuildTagOptions(draft.tagIds());
        rebuildPaymentOptions();
        setSelectedCategory(draft.categoryId());
        setSelectedPayment(selectedPaymentMethod);
        setSelectedTags(draft.tagIds());
        boolean invalidSelectionsRemoved = removeInvalidSelections(draft.tagIds());
        savedDate = draft.date().trim();
        savedType = draft.type();
        baselineCategoryId = selectedCategoryId;
        baselinePaymentMethod = selectedPaymentMethod;
        persistedDraftPresent = true;
        draftLoadFailed = false;
        status.setText(invalidSelectionsRemoved
                ? "草稿已恢复；原分类或标签已失效，请重新确认；其他字段未清空。"
                : "草稿已恢复；尚未写入账本。");
    }

    /** Loads the saved draft on the background executor and applies it on the EDT. */
    public void loadPersistedDraft() {
        requireEventDispatchThread();
        if (draftService == null || busy || mode == EntryMode.EDIT) {
            return;
        }
        startOperation("正在读取已保存草稿……");
        executeBackground(() -> {
            EntryDraft loadedDraft = null;
            RuntimeException failure = null;
            try {
                loadedDraft = draftService.load().orElse(null);
            } catch (RuntimeException exception) {
                failure = logFailure("Failed to load entry draft.", exception);
            }
            EntryDraft result = loadedDraft;
            RuntimeException error = failure;
            SwingUtilities.invokeLater(() -> applyLoadedDraft(result, error));
        }, "读取草稿任务无法启动。");
    }

    /** Saves exactly the values currently shown; failure leaves the page active. */
    public void saveDraft(Consumer<Boolean> completion) {
        requireEventDispatchThread();
        Objects.requireNonNull(completion, "completion");
        if (mode == EntryMode.EDIT || busy || cleanupPending) {
            completion.accept(false);
            return;
        }
        if (draftService == null) {
            status.setText("草稿存储未配置，无法保存；当前仍留在记账页。");
            completion.accept(false);
            return;
        }
        if (draftLoadFailed && !hasDirtyDraft()) {
            status.setText("原草稿读取失败且表单为空；如需离开，请选择“不保存”清理草稿。");
            completion.accept(false);
            return;
        }
        EntryDraft draft = snapshotDraft().toEntryDraft();
        startOperation("正在保存草稿……");
        executeBackground(() -> {
            RuntimeException failure = null;
            try {
                draftService.save(draft);
            } catch (RuntimeException exception) {
                failure = logFailure("Failed to save entry draft.", exception);
            }
            RuntimeException error = failure;
            SwingUtilities.invokeLater(() -> applyDraftSave(error, completion));
        }, "保存草稿任务无法启动。", completion);
    }

    /** Deletes the saved draft and clears the current form only after deletion succeeds. */
    public void discardDraft(Consumer<Boolean> completion) {
        requireEventDispatchThread();
        Objects.requireNonNull(completion, "completion");
        if (mode == EntryMode.EDIT) {
            completion.accept(true);
            return;
        }
        if (busy || cleanupPending) {
            completion.accept(false);
            return;
        }
        if (draftService == null) {
            resetNewForm();
            submissionId = UUID.randomUUID();
            persistedDraftPresent = false;
            status.setText("草稿已清理。");
            completion.accept(true);
            return;
        }
        startOperation("正在清理草稿……");
        executeBackground(() -> {
            RuntimeException failure = null;
            try {
                draftService.clear();
            } catch (RuntimeException exception) {
                failure = logFailure("Failed to clear entry draft.", exception);
            }
            RuntimeException error = failure;
            SwingUtilities.invokeLater(() -> applyDraftClear(error, completion));
        }, "清理草稿任务无法启动。", completion);
    }

    public void renderOverview(com.starflow.application.statistics.EntryOverviewView view) {
        requireEventDispatchThread();
        overviewPanel.render(view);
    }

    public void setOverviewViewAllAction(Runnable action) {
        overviewPanel.setViewAllAction(action);
    }

    public void setOverviewViewDetailAction(Consumer<UUID> action) {
        overviewPanel.setViewDetailAction(action);
    }

    public void setOverviewEditAction(java.util.function.Consumer<UUID> action) {
        overviewPanel.setEditAction(action);
    }

    private void validateDraftInView() {
        requireEventDispatchThread();
        EntryDraftValidator.ValidationResult result = validateDraft();
        showErrors(result);
        validateCategoryAndTags();
        status.setText(result.isValid() && categoryError.getText().isEmpty() && tagError.getText().isEmpty()
                ? "字段检查已通过；当前草稿仍在页面中。"
                : "请先修正标记的字段；当前草稿仍在页面中。");
    }

    private JComponent header() {
        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);
        JPanel titles = new JPanel(new BorderLayout(0, 4));
        titles.setOpaque(false);
        titleLabel.setFont(com.starflow.ui.theme.UiTokens.uiFont(24, java.awt.Font.BOLD));
        titleLabel.setForeground(com.starflow.ui.theme.UiTokens.TEXT_PRIMARY);
        subtitleLabel.setFont(com.starflow.ui.theme.UiTokens.uiFont(13, java.awt.Font.PLAIN));
        subtitleLabel.setForeground(com.starflow.ui.theme.UiTokens.TEXT_SECONDARY);
        titles.add(titleLabel, BorderLayout.NORTH);
        titles.add(subtitleLabel, BorderLayout.CENTER);
        header.add(titles, BorderLayout.NORTH);

        JPanel aiBar = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(10, 0), 12,
                com.starflow.ui.theme.UiTokens.ELEVATED_BG,
                com.starflow.ui.theme.UiTokens.BORDER_STRONG,
                false, new Insets(5, 10, 5, 8));
        JPanel aiBadge = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(), 8,
                com.starflow.ui.theme.UiTokens.BRAND_SOFT, null, false, new Insets(5, 6, 5, 6));
        aiBadge.add(new JLabel(com.starflow.ui.component.UIComponents.brandStarIcon(
                14, com.starflow.ui.theme.UiTokens.BRAND)), BorderLayout.CENTER);
        aiBar.add(aiBadge, BorderLayout.WEST);

        aiInput.setFont(com.starflow.ui.theme.UiTokens.uiFont(13, java.awt.Font.PLAIN));
        aiInput.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        aiInput.setOpaque(false);
        aiInput.setMinimumSize(new Dimension(200, 32));
        aiInput.setPreferredSize(new Dimension(520, 32));
        aiBar.add(aiInput, BorderLayout.CENTER);

        com.starflow.ui.component.UIComponents.styleSoftButton(parseAiButton);
        parseAiButton.setPreferredSize(new Dimension(72, 32));
        parseAiButton.setMinimumSize(new Dimension(72, 32));
        aiBar.add(parseAiButton, BorderLayout.EAST);
        header.add(aiBar, BorderLayout.CENTER);

        JPanel noteRow = new JPanel(new BorderLayout());
        noteRow.setOpaque(false);
        noteRow.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        noteRow.add(aiResultLabel, BorderLayout.WEST);
        header.add(noteRow, BorderLayout.SOUTH);
        return header;
    }

    private JComponent mainColumn() {
        JPanel column = new JPanel(new BorderLayout(0, 12));
        column.setOpaque(false);
        column.add(header(), BorderLayout.NORTH);
        column.add(body(), BorderLayout.CENTER);
        column.add(bottomActionBar(), BorderLayout.SOUTH);
        return column;
    }

    private void showAiUnavailable() {
        aiResultLabel.setText("交互演示，当前未接入真实模型；未填充或保存任何内容。");
        aiResultLabel.setForeground(com.starflow.ui.theme.UiTokens.BRAND);
        toast.show(this, "AI 自然语言解析当前尚未开放");
    }

    private JComponent body() {
        com.starflow.ui.component.UIComponents.ScrollablePanel wrapper =
                com.starflow.ui.component.UIComponents.scrollablePanel(new BorderLayout(0, 14));
        wrapper.setOpaque(false);
        wrapper.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 4));
        wrapper.add(entryFormCard(), BorderLayout.NORTH);

        JScrollPane scrollPane = new JScrollPane(wrapper);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getViewport().setBackground(com.starflow.ui.theme.UiTokens.APP_BG);
        scrollPane.setBackground(com.starflow.ui.theme.UiTokens.APP_BG);
        scrollPane.getVerticalScrollBar().setUnitIncrement(18);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return scrollPane;
    }

    private JPanel entryFormCard() {
        JPanel card = com.starflow.ui.component.UIComponents.card(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        int row = 0;

        // 1. Segmented type control
        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);
        JPanel segmented = com.starflow.ui.component.UIComponents.roundedBox(
                new FlowLayout(FlowLayout.LEFT, 3, 0), 11,
                com.starflow.ui.theme.UiTokens.SURFACE_MUTED,
                com.starflow.ui.theme.UiTokens.BORDER, false, new Insets(3, 3, 3, 3));
        styleTypeBox(expenseType);
        styleTypeBox(incomeType);
        segmented.add(expenseType);
        segmented.add(incomeType);
        topRow.add(segmented, BorderLayout.WEST);

        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(topRow, gbc);

        // 2. Amount block
        JPanel amountBlock = new JPanel(new BorderLayout(0, 6));
        amountBlock.setOpaque(false);
        amountBlock.add(com.starflow.ui.component.UIComponents.fieldLabel("金额（元）"), BorderLayout.NORTH);
        JPanel amountBox = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(8, 0), 13,
                com.starflow.ui.theme.UiTokens.ELEVATED_BG,
                com.starflow.ui.theme.UiTokens.BORDER_STRONG, false, new Insets(8, 14, 8, 14));
        currencySymbol.setFont(com.starflow.ui.theme.UiTokens.numberFont(26, java.awt.Font.BOLD));
        currencySymbol.setForeground(com.starflow.ui.theme.UiTokens.EXPENSE);
        amountBox.add(currencySymbol, BorderLayout.WEST);
        amountField.setName("entry.amount");
        amountField.setFont(com.starflow.ui.theme.UiTokens.numberFont(32, java.awt.Font.BOLD));
        amountField.setHorizontalAlignment(SwingConstants.LEFT);
        amountField.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        amountField.setOpaque(false);
        amountField.putClientProperty("JTextField.placeholderText", "0.00");
        amountField.setPreferredSize(new Dimension(240, 44));
        amountBox.add(amountField, BorderLayout.CENTER);
        amountBlock.add(amountBox, BorderLayout.CENTER);
        amountBlock.add(amountError, BorderLayout.SOUTH);

        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(amountBlock, gbc);

        // 3. Purpose
        purposeField.setName("entry.purpose");
        purposeField.setFont(com.starflow.ui.theme.UiTokens.uiFont(14, java.awt.Font.PLAIN));
        purposeField.setPreferredSize(new Dimension(240, com.starflow.ui.theme.UiTokens.CONTROL_HEIGHT));
        purposeField.putClientProperty("JTextField.placeholderText", "例如：和同学吃午饭");
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(fieldBlock("用途", purposeField, purposeError), gbc);

        // 4. Category (with manage metadata link aligned on the right, matching web prototype)
        categoryBox.setFont(com.starflow.ui.theme.UiTokens.uiFont(14, java.awt.Font.PLAIN));
        categoryBox.setPreferredSize(new Dimension(240, com.starflow.ui.theme.UiTokens.CONTROL_HEIGHT));
        JPanel catBlock = new JPanel(new BorderLayout(0, 5));
        catBlock.setOpaque(false);
        JPanel catLabelBar = new JPanel(new BorderLayout());
        catLabelBar.setOpaque(false);
        catLabelBar.add(com.starflow.ui.component.UIComponents.fieldLabel("分类（必选）"), BorderLayout.WEST);
        com.starflow.ui.component.UIComponents.styleLinkButton(manageMetadataButton);
        catLabelBar.add(manageMetadataButton, BorderLayout.EAST);
        catBlock.add(catLabelBar, BorderLayout.NORTH);
        catBlock.add(categoryBox, BorderLayout.CENTER);
        categoryError.setFont(com.starflow.ui.theme.UiTokens.uiFont(12, java.awt.Font.PLAIN));
        catBlock.add(categoryError, BorderLayout.SOUTH);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(catBlock, gbc);

        // 5. Date & Optional Time (2-column)
        dateField.setName("entry.date");
        dateField.setFont(com.starflow.ui.theme.UiTokens.uiFont(14, java.awt.Font.PLAIN));
        dateField.setPreferredSize(new Dimension(160, com.starflow.ui.theme.UiTokens.CONTROL_HEIGHT));
        timeField.setName("entry.time");
        timeField.setFont(com.starflow.ui.theme.UiTokens.uiFont(14, java.awt.Font.PLAIN));
        timeField.setPreferredSize(new Dimension(160, com.starflow.ui.theme.UiTokens.CONTROL_HEIGHT));
        timeField.putClientProperty("JTextField.placeholderText", "仅日期（可选，如 12:30:00）");
        JPanel dateTimeRow = new JPanel(new java.awt.GridLayout(1, 2, 16, 0));
        dateTimeRow.setOpaque(false);
        dateTimeRow.add(fieldBlock("日期（yyyy-MM-dd）", dateField, dateError));
        dateTimeRow.add(fieldBlock("时间（可选）", timeField, timeError));
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(dateTimeRow, gbc);

        // 6. Tags
        tagPanel.setOpaque(false);
        JPanel tagBox = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(), 10,
                com.starflow.ui.theme.UiTokens.ELEVATED_BG,
                com.starflow.ui.theme.UiTokens.BORDER_STRONG, false, new Insets(6, 10, 6, 10));
        tagBox.setMinimumSize(new Dimension(200, 42));
        tagBox.add(tagPanel, BorderLayout.CENTER);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(fieldBlock("标签（最多 10 个）", tagBox, tagError), gbc);

        // 7. Payment method (button pills matching web prototype, synced with paymentBox)
        paymentButtonsPanel.setOpaque(false);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 14, 0);
        card.add(fieldBlock("支付方式", paymentButtonsPanel, null), gbc);

        // 8. Note
        noteArea.setFont(com.starflow.ui.theme.UiTokens.uiFont(14, java.awt.Font.PLAIN));
        noteArea.setLineWrap(true);
        noteArea.setWrapStyleWord(true);
        noteArea.putClientProperty("JTextArea.placeholderText", "补充说明（可选）");
        JScrollPane noteScroll = new JScrollPane(noteArea);
        noteScroll.setPreferredSize(new Dimension(240, 76));
        noteScroll.setBorder(BorderFactory.createLineBorder(com.starflow.ui.theme.UiTokens.BORDER_STRONG));
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 0, 0);
        card.add(fieldBlock("备注", noteScroll, noteError), gbc);

        return card;
    }

    private JPanel bottomActionBar() {
        JPanel bar = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(12, 0), 14,
                com.starflow.ui.theme.UiTokens.ELEVATED_BG,
                com.starflow.ui.theme.UiTokens.BORDER, false, new Insets(10, 16, 10, 16));

        status.setFont(com.starflow.ui.theme.UiTokens.uiFont(12, java.awt.Font.PLAIN));
        status.setForeground(com.starflow.ui.theme.UiTokens.TEXT_SECONDARY);
        JPanel statusWrap = com.starflow.ui.component.UIComponents.roundedBox(
                new FlowLayout(FlowLayout.LEFT, 0, 0), 999,
                com.starflow.ui.theme.UiTokens.SURFACE_MUTED, null, false, new Insets(4, 12, 4, 12));
        statusWrap.add(status);
        bar.add(statusWrap, BorderLayout.WEST);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.setOpaque(false);
        com.starflow.ui.component.UIComponents.styleGhostButton(retryCleanupButton);
        retryCleanupButton.setVisible(cleanupPending);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(validateButton);
        saveButton.setPreferredSize(new Dimension(112, 36));
        rightActions.add(retryCleanupButton);
        rightActions.add(validateButton);
        rightActions.add(saveButton);
        bar.add(rightActions, BorderLayout.EAST);
        return bar;
    }

    private static JPanel fieldBlock(String label, JComponent control, JLabel error) {
        JPanel block = new JPanel(new BorderLayout(0, 5));
        block.setOpaque(false);
        block.add(com.starflow.ui.component.UIComponents.fieldLabel(label), BorderLayout.NORTH);
        block.add(control, BorderLayout.CENTER);
        if (error != null) {
            error.setFont(com.starflow.ui.theme.UiTokens.uiFont(12, java.awt.Font.PLAIN));
            block.add(error, BorderLayout.SOUTH);
        }
        return block;
    }

    private static JCheckBox createSegmentCheck(String text, boolean selected) {
        JCheckBox box = new JCheckBox(text, selected) {
            @Override
            protected void paintComponent(java.awt.Graphics g0) {
                java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
                try {
                    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    if (isSelected()) {
                        g.setColor(com.starflow.ui.theme.UiTokens.ELEVATED_BG);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 9, 9);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(g0);
            }
        };
        box.setIcon(new javax.swing.Icon() {
            @Override public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) { }
            @Override public int getIconWidth() { return 0; }
            @Override public int getIconHeight() { return 0; }
        });
        box.setOpaque(false);
        box.setContentAreaFilled(false);
        box.setFocusPainted(false);
        box.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        box.setHorizontalAlignment(SwingConstants.CENTER);
        return box;
    }

    private void styleTypeBox(JCheckBox box) {
        boolean selected = box.isSelected();
        boolean isExpense = box == expenseType;
        box.setFont(com.starflow.ui.theme.UiTokens.uiFont(13,
                selected ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
        box.setBorder(BorderFactory.createEmptyBorder(6, 20, 6, 20));
        box.setForeground(selected
                ? (isExpense ? com.starflow.ui.theme.UiTokens.EXPENSE
                : com.starflow.ui.theme.UiTokens.INCOME)
                : com.starflow.ui.theme.UiTokens.TEXT_SECONDARY);
        currencySymbol.setForeground(currentType() == BillType.INCOME
                ? com.starflow.ui.theme.UiTokens.INCOME
                : com.starflow.ui.theme.UiTokens.EXPENSE);
        box.repaint();
    }

    private static int addPairField(JPanel form, GridBagConstraints constraints, int row,
                                    String firstLabel, JComponent first, JLabel firstError,
                                    String secondLabel, JComponent second, JLabel secondError) {
        constraints.gridwidth = 1;
        constraints.gridy = row;
        constraints.gridx = 0;
        constraints.weightx = 0;
        form.add(new JLabel(firstLabel), constraints);
        constraints.gridx = 1;
        constraints.weightx = 1;
        JPanel firstPanel = new JPanel(new BorderLayout());
        firstPanel.setOpaque(false);
        firstPanel.add(first, BorderLayout.CENTER);
        firstPanel.add(firstError, BorderLayout.SOUTH);
        form.add(firstPanel, constraints);
        constraints.gridx = 2;
        constraints.weightx = 0;
        form.add(new JLabel(secondLabel), constraints);
        constraints.gridx = 3;
        constraints.weightx = 1;
        JPanel secondPanel = new JPanel(new BorderLayout());
        secondPanel.setOpaque(false);
        secondPanel.add(second, BorderLayout.CENTER);
        secondPanel.add(secondError, BorderLayout.SOUTH);
        form.add(secondPanel, constraints);
        return row + 1;
    }

    private void submitDraft() {
        requireEventDispatchThread();
        if (busy || submitting || cleanupPending) {
            return;
        }
        EntryDraftValidator.ValidationResult validation = validateDraft();
        showErrors(validation);
        validateCategoryAndTags();
        if (!validation.isValid() || !categoryError.getText().isEmpty()
                || !tagError.getText().isEmpty()) {
            status.setText("请先修正标记的字段；当前草稿仍在页面中。");
            return;
        }
        if (presenter == null) {
            status.setText(SERVICE_UNAVAILABLE_MESSAGE);
            return;
        }

        EntryMode submittedMode = mode;
        UUID submittedBillId = editingBillId;
        long submittedRevision = editingBaseRevision;
        EntryDraft draft = snapshotDraft().toEntryDraft();
        submitting = true;
        startOperation(submittedMode == EntryMode.EDIT
                ? "正在保存修改；保存完成前不会重复提交。"
                : "正在保存账单；保存完成前不会重复提交。");
        executeBackground(() -> {
            Result<CommandSuccess<Bill>> submission;
            try {
                submission = submittedMode == EntryMode.EDIT
                        ? presenter.update(draft, submittedBillId, submittedRevision)
                        : presenter.submit(draft);
                if (submission == null) {
                    throw new IllegalStateException("EntryPresenter returned null");
                }
            } catch (RuntimeException exception) {
                logFailure("Entry submission service failed.", exception);
                submission = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                        "保存服务异常；当前草稿仍保留。", List.of(), null, null, exception);
            }

            RuntimeException cleanupFailure = null;
            if (submittedMode == EntryMode.NEW && submission instanceof Result.Success<?>
                    && draftService != null) {
                try {
                    draftService.clear();
                } catch (RuntimeException exception) {
                    cleanupFailure = logFailure(
                            "Bill was saved but its entry draft could not be cleared.", exception);
                }
            }
            Result<CommandSuccess<Bill>> result = submission;
            RuntimeException cleanupError = cleanupFailure;
            SwingUtilities.invokeLater(() ->
                    applySubmissionResult(result, cleanupError, submittedMode));
        }, "保存任务无法启动。");
    }

    private void applyLoadedDraft(EntryDraft draft, RuntimeException failure) {
        requireEventDispatchThread();
        finishOperation();
        if (failure != null) {
            persistedDraftPresent = true;
            draftLoadFailed = true;
            status.setText("草稿读取失败：" + failure.getMessage() + " 当前页面为空。");
        } else if (draft != null) {
            restoreDraft(new DraftSnapshot(draft.submissionId(), draft.amount(), draft.date(),
                    draft.time(), draft.purpose(), draft.type(), draft.categoryId(), draft.tagIds(),
                    draft.paymentMethod(), draft.note()));
        } else {
            persistedDraftPresent = false;
            draftLoadFailed = false;
            status.setText(DRAFT_NOT_SAVED_MESSAGE);
        }
        operationFinished.run();
    }

    private void applyDraftSave(RuntimeException failure, Consumer<Boolean> completion) {
        requireEventDispatchThread();
        finishOperation();
        if (failure == null) {
            persistedDraftPresent = true;
            draftLoadFailed = false;
            status.setText("草稿已保存；下次进入记一笔时可继续。");
        } else {
            status.setText("草稿保存失败：" + failure.getMessage() + " 当前仍留在记账页。");
        }
        completion.accept(failure == null);
        operationFinished.run();
    }

    private void applyDraftClear(RuntimeException failure, Consumer<Boolean> completion) {
        requireEventDispatchThread();
        finishOperation();
        if (failure == null) {
            persistedDraftPresent = false;
            draftLoadFailed = false;
            resetNewForm();
            submissionId = UUID.randomUUID();
            status.setText("草稿已清理。");
        } else {
            status.setText("草稿清理失败：" + failure.getMessage() + " 当前仍留在记账页。");
        }
        completion.accept(failure == null);
        operationFinished.run();
    }

    private void applySubmissionResult(Result<CommandSuccess<Bill>> submission,
                                       RuntimeException cleanupFailure, EntryMode submittedMode) {
        requireEventDispatchThread();
        submitting = false;
        finishOperation();
        if (submission instanceof Result.Success<CommandSuccess<Bill>> success) {
            CommandSuccess<Bill> value = success.value();
            if (value == null) {
                status.setText("保存结果缺少账单信息；当前输入仍保留。");
                operationFinished.run();
                return;
            }
            if (submittedMode == EntryMode.NEW && cleanupFailure != null) {
                cleanupPending = true;
                persistedDraftPresent = true;
                updateControlAvailability();
                status.setText("账单已保存，但草稿清理失败：" + cleanupFailure.getMessage()
                        + " 请重试清理后再离开。");
                operationFinished.run();
                return;
            }

            String successMessage = value.committed()
                    ? (submittedMode == EntryMode.EDIT ? "账单修改已保存。" : "账单已保存。")
                    : "相同提交已存在，本次未重复写入。";
            if (!value.warnings().isEmpty()) {
                successMessage += " 有 " + value.warnings().size() + " 个通知警告；无需重复提交。";
            }
            status.setText(successMessage);
            needsReconfirmation = false;
            if (submittedMode == EntryMode.EDIT) {
                editBaseline = snapshotContent();
                editingBaseRevision = value.revision();
                editSavedAction.accept(value.value());
            } else {
                persistedDraftPresent = false;
                draftLoadFailed = false;
                clearAfterBillSuccess();
                entrySavedAction.accept(value.value());
            }
            updateControlAvailability();
            operationFinished.run();
            return;
        }

        Result.Failure<CommandSuccess<Bill>> failure =
                (Result.Failure<CommandSuccess<Bill>>) submission;
        if (failure.code() == ErrorCode.VALIDATION_ERROR) {
            showErrors(EntryDraftValidator.fromFailure(failure));
            showSelectionErrors(failure.fieldErrors());
        }
        switch (failure.code()) {
            case SUBMISSION_CONFLICT -> status.setText(
                    "该提交标识对应的账单内容不一致；账单已存在，当前草稿已保留，请核对后再决定。");
            case STALE_SNAPSHOT -> {
                refreshSnapshotForReconfirmation();
                status.setText("数据已刷新；请重新确认当前内容后再次保存，系统不会自动重放。");
            }
            case BUSY -> status.setText("另一项修改正在保存；当前输入已保留，请稍后重试。");
            case STORAGE_WRITE_FAILED -> status.setText(
                    "账本写入失败；当前输入已保留，请检查数据目录后重试。");
            case NOT_FOUND -> status.setText("目标账单已不存在；当前修改仍保留，请返回列表刷新。");
            default -> status.setText(failure.message() + " 当前输入仍保留。");
        }
        needsReconfirmation = failure.code() == ErrorCode.STALE_SNAPSHOT;
        updateControlAvailability();
        operationFinished.run();
    }

    private void refreshSnapshotForReconfirmation() {
        snapshotRefreshAction.run();
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot != null) {
            if (mode == EntryMode.EDIT) {
                editingBaseRevision = snapshot.revision();
            }
            reconcileSelections();
        }
    }

    private EntryDraftValidator.ValidationResult validateDraft() {
        return EntryDraftValidator.validate(amountField.getText(), dateField.getText(),
                timeField.getText(), purposeField.getText(), noteArea.getText(), clock);
    }

    private void validateCategoryAndTags() {
        categoryError.setText(selectedCategoryId == null ? "请选择分类。" : "");
        tagError.setText(selectedTagIds().size() > Bill.MAX_TAGS ? "标签最多 10 个。" : "");
    }

    private EntryDraft currentEntryDraft() {
        return snapshotDraft().toEntryDraft();
    }

    private void resetNewForm() {
        amountField.setText("");
        timeField.setText("");
        purposeField.setText("");
        noteArea.setText("");
        savedDate = LocalDate.now(clock).toString();
        dateField.setText(savedDate);
        savedType = BillType.EXPENSE;
        setTypeWithoutPrompt(savedType);
        selectedCategoryId = initialCategoryId();
        selectedPaymentMethod = null;
        baselineCategoryId = selectedCategoryId;
        baselinePaymentMethod = null;
        rebuildCategoryOptions();
        rebuildTagOptions(List.of());
        rebuildPaymentOptions();
        setSelectedCategory(selectedCategoryId);
        setSelectedPayment(null);
        clearFieldErrors();
    }

    private UUID initialCategoryId() {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            return null;
        }
        UUID fromSettings = currentType() == BillType.INCOME
                ? snapshot.data().settings().defaultIncomeCategoryId()
                : snapshot.data().settings().defaultExpenseCategoryId();
        Category category = fromSettings == null ? null : snapshot.categoriesById().get(fromSettings);
        if (category != null && category.enabled() && category.scope().supports(currentType())) {
            return category.id();
        }
        return snapshot.data().categories().stream()
                .filter(Category::enabled)
                .filter(categoryValue -> categoryValue.scope().supports(currentType()))
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .map(Category::id)
                .findFirst()
                .orElse(null);
    }

    private void clearAfterBillSuccess() {
        String date = dateField.getText().trim();
        BillType type = currentType();
        amountField.setText("");
        timeField.setText("");
        purposeField.setText("");
        noteArea.setText("");
        setSelectedTags(List.of());
        savedDate = date;
        savedType = type;
        submissionId = UUID.randomUUID();
        needsReconfirmation = false;
        clearFieldErrors();
        removeInvalidSelections();
        baselineCategoryId = selectedCategoryId;
        baselinePaymentMethod = selectedPaymentMethod;
    }

    private void retryCommittedDraftCleanup() {
        requireEventDispatchThread();
        if (!cleanupPending || busy || draftService == null) {
            return;
        }
        startOperation("正在重试清理已提交账单对应的草稿……");
        executeBackground(() -> {
            RuntimeException failure = null;
            try {
                draftService.clear();
            } catch (RuntimeException exception) {
                failure = logFailure("Retrying entry draft cleanup failed.", exception);
            }
            RuntimeException error = failure;
            SwingUtilities.invokeLater(() -> applyCommittedDraftCleanup(error));
        }, "草稿清理任务无法启动。");
    }

    private void applyCommittedDraftCleanup(RuntimeException failure) {
        requireEventDispatchThread();
        busy = false;
        if (failure == null) {
            cleanupPending = false;
            persistedDraftPresent = false;
            draftLoadFailed = false;
            clearAfterBillSuccess();
            status.setText("账单已保存，旧草稿已清理。");
        } else {
            status.setText("账单已保存，但草稿清理仍失败：" + failure.getMessage()
                    + " 请重试清理后再离开。");
        }
        updateControlAvailability();
        operationFinished.run();
    }

    private void typeSelectionChanged(JCheckBox selected, JCheckBox other) {
        if (updatingType) {
            return;
        }
        keepSingleType(selected, other);
        refreshTypeStyles();
        UUID previousCategory = selectedCategoryId;
        rebuildCategoryOptions();
        AppSnapshot snapshot = snapshotSource.get();
        Category category = snapshot == null || previousCategory == null
                ? null : snapshot.categoriesById().get(previousCategory);
        if (category == null || !category.scope().supports(currentType())) {
            selectedCategoryId = null;
            setSelectedCategory(null);
            if (previousCategory != null) {
                status.setText("收支类型已切换；原分类不兼容，已清空分类，标签和其他字段保留。");
            }
        } else {
            setSelectedCategory(previousCategory);
        }
    }

    private void refreshTypeStyles() {
        styleTypeBox(expenseType);
        styleTypeBox(incomeType);
    }

    private void setTypeWithoutPrompt(BillType type) {
        updatingType = true;
        try {
            boolean expense = type != BillType.INCOME;
            expenseType.setSelected(expense);
            incomeType.setSelected(!expense);
            refreshTypeStyles();
        } finally {
            updatingType = false;
        }
    }

    private void rebuildCategoryOptions() {
        AppSnapshot snapshot = snapshotSource.get();
        List<Category> categories = new ArrayList<>();
        if (snapshot != null) {
            categories.addAll(snapshot.data().categories().stream()
                    .filter(Category::enabled)
                    .filter(category -> category.scope().supports(currentType()))
                    .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                    .toList());
            Category current = selectedCategoryId == null ? null
                    : snapshot.categoriesById().get(selectedCategoryId);
            boolean keepOriginalDisabledCategory = mode == EntryMode.EDIT
                    && current != null
                    && !current.enabled()
                    && Objects.equals(current.id(), editingOriginalCategoryId)
                    && current.scope().supports(currentType());
            if (keepOriginalDisabledCategory
                    && categories.stream().noneMatch(category -> category.id().equals(current.id()))) {
                categories.add(current);
                categories.sort(DisplayNameOrder.comparator(Category::name, Category::id));
            }
        }
        updatingType = true;
        try {
            categoryBox.removeAllItems();
            for (Category category : categories) {
                categoryBox.addItem(new CategoryChoice(category));
            }
            setSelectedCategory(selectedCategoryId);
        } finally {
            updatingType = false;
        }
    }

    private void rebuildTagOptions(Collection<UUID> selected) {
        AppSnapshot snapshot = snapshotSource.get();
        Set<UUID> requested = selected == null ? Set.of() : new LinkedHashSet<>(selected);
        tagPanel.removeAll();
        tagChecks.clear();
        if (snapshot != null) {
            List<Tag> tags = new ArrayList<>(snapshot.data().tags().stream()
                    .filter(tag -> tag.enabled() || requested.contains(tag.id()))
                    .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                    .toList());
            for (Tag tag : tags) {
                JCheckBox check = new JCheckBox(tag.name() + (tag.enabled() ? "" : "（已停用）"));
                check.setSelected(requested.contains(tag.id()));
                check.addActionListener(event -> tagSelectionChanged(check));
                tagChecks.put(tag.id(), check);
                tagPanel.add(check);
            }
        }
        if (tagChecks.isEmpty()) {
            JLabel empty = com.starflow.ui.component.UIComponents.tertiary("暂无可用标签，可在右上角“管理分类和标签”中添加");
            tagPanel.add(empty);
        }
        tagPanel.revalidate();
        tagPanel.repaint();
        validateTagLimit();
    }

    private void rebuildPaymentOptions() {
        PaymentMethod selected = selectedPaymentMethod;
        paymentBox.removeAllItems();
        paymentButtonsPanel.removeAll();
        paymentButtons.clear();
        paymentBox.addItem(new PaymentChoice("未指定", null));
        addPaymentPill("未指定", null);
        for (PaymentMethod method : PaymentMethod.values()) {
            String label = switch (method) {
                case WECHAT -> "微信";
                case ALIPAY -> "支付宝";
                case BANK_CARD -> "银行卡";
                case CASH -> "现金";
                case OTHER -> "其他";
            };
            paymentBox.addItem(new PaymentChoice(label, method));
            addPaymentPill(label, method);
        }
        paymentButtonsPanel.revalidate();
        paymentButtonsPanel.repaint();
        setSelectedPayment(selected);
    }

    private void addPaymentPill(String label, PaymentMethod method) {
        JButton btn = new JButton(label);
        btn.putClientProperty("paymentMethod", method);
        btn.setFont(com.starflow.ui.theme.UiTokens.uiFont(13, java.awt.Font.PLAIN));
        btn.setMargin(new Insets(6, 14, 6, 14));
        btn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        btn.addActionListener(event -> {
            if (!busy && !submitting && !cleanupPending) {
                setSelectedPayment(method);
            }
        });
        paymentButtons.add(btn);
        paymentButtonsPanel.add(btn);
    }

    private void refreshPaymentButtonStyles() {
        for (JButton btn : paymentButtons) {
            PaymentMethod method = (PaymentMethod) btn.getClientProperty("paymentMethod");
            boolean active = method == selectedPaymentMethod;
            if (active) {
                com.starflow.ui.component.UIComponents.styleSoftButton(btn);
            } else {
                com.starflow.ui.component.UIComponents.styleSecondaryButton(btn);
            }
            btn.setMargin(new Insets(6, 14, 6, 14));
        }
    }

    private void tagSelectionChanged(JCheckBox selected) {
        if (selected.isSelected() && selectedTagIds().size() > Bill.MAX_TAGS) {
            selected.setSelected(false);
            tagError.setText("标签最多 10 个。");
            status.setText("标签最多 10 个；本次多选未生效。");
        } else {
            tagError.setText("");
        }
        validateTagLimit();
    }

    private void validateTagLimit() {
        int selectedCount = selectedTagIds().size();
        for (JCheckBox check : tagChecks.values()) {
            check.setEnabled(!busy && !submitting && !cleanupPending
                    && (check.isSelected() || selectedCount < Bill.MAX_TAGS));
        }
        if (selectedCount > Bill.MAX_TAGS) {
            tagError.setText("标签最多 10 个。");
        }
    }

    private boolean removeInvalidSelections() {
        return removeInvalidSelections(selectedTagIds());
    }

    private boolean removeInvalidSelections(Collection<UUID> requestedTagIds) {
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            selectedCategoryId = null;
            setSelectedCategory(null);
            setSelectedTags(List.of());
            return true;
        }
        boolean changed = false;
        if (selectedCategoryId != null) {
            Category category = snapshot.categoriesById().get(selectedCategoryId);
            boolean editKeepsOriginal = mode == EntryMode.EDIT
                    && Objects.equals(selectedCategoryId, editingOriginalCategoryId);
            if (category == null || !category.scope().supports(currentType())
                    || (!category.enabled() && !editKeepsOriginal)) {
                selectedCategoryId = null;
                setSelectedCategory(null);
                changed = true;
            }
        }
        List<UUID> currentTags = requestedTagIds == null
                ? List.of() : List.copyOf(new LinkedHashSet<>(requestedTagIds));
        Set<UUID> validTags = new LinkedHashSet<>();
        for (UUID tagId : currentTags) {
            Tag tag = snapshot.tagsById().get(tagId);
            boolean editKeepsOriginal = mode == EntryMode.EDIT && editBaseline != null
                    && editBaseline.tagIds().contains(tagId);
            if (tag != null && (tag.enabled() || editKeepsOriginal)) {
                validTags.add(tagId);
            } else {
                changed = true;
            }
        }
        if (validTags.size() != currentTags.size()) {
            rebuildTagOptions(validTags);
            setSelectedTags(validTags);
        }
        if (selectedPaymentMethod != null) {
            setSelectedPayment(selectedPaymentMethod);
        }
        return changed;
    }

    private void setSelectedCategory(UUID categoryId) {
        selectedCategoryId = categoryId;
        updatingType = true;
        try {
            if (categoryId == null) {
                categoryBox.setSelectedItem(null);
                return;
            }
            for (int index = 0; index < categoryBox.getItemCount(); index++) {
                CategoryChoice choice = categoryBox.getItemAt(index);
                if (choice.category().id().equals(categoryId)) {
                    categoryBox.setSelectedIndex(index);
                    return;
                }
            }
            categoryBox.setSelectedItem(null);
        } finally {
            updatingType = false;
        }
    }

    private void setSelectedPayment(PaymentMethod paymentMethod) {
        selectedPaymentMethod = paymentMethod;
        for (int index = 0; index < paymentBox.getItemCount(); index++) {
            PaymentChoice choice = paymentBox.getItemAt(index);
            if (choice.paymentMethod() == paymentMethod) {
                paymentBox.setSelectedIndex(index);
                refreshPaymentButtonStyles();
                return;
            }
        }
        paymentBox.setSelectedIndex(0);
        refreshPaymentButtonStyles();
    }

    private static PaymentMethod parsePaymentMethodOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PaymentMethod.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private void startOperation(String message) {
        busy = true;
        updateControlAvailability();
        status.setText(message);
    }

    private void finishOperation() {
        busy = false;
        updateControlAvailability();
    }

    private void updateControlAvailability() {
        boolean enabled = !busy && !submitting && !cleanupPending;
        setFormEnabled(enabled);
        saveButton.setEnabled(enabled && presenter != null);
        manageMetadataButton.setEnabled(enabled && manageMetadataAction != null);
        retryCleanupButton.setEnabled(!busy && cleanupPending);
        retryCleanupButton.setVisible(cleanupPending);
    }

    private void setFormEnabled(boolean enabled) {
        amountField.setEnabled(enabled);
        dateField.setEnabled(enabled);
        timeField.setEnabled(enabled);
        purposeField.setEnabled(enabled);
        expenseType.setEnabled(enabled);
        incomeType.setEnabled(enabled);
        categoryBox.setEnabled(enabled);
        paymentBox.setEnabled(enabled);
        for (JButton btn : paymentButtons) {
            btn.setEnabled(enabled);
        }
        noteArea.setEnabled(enabled);
        validateButton.setEnabled(enabled);
        for (JCheckBox check : tagChecks.values()) {
            check.setEnabled(enabled && (check.isSelected()
                    || selectedTagIds().size() < Bill.MAX_TAGS));
        }
    }

    private void clearFieldErrors() {
        amountError.setText("");
        dateError.setText("");
        timeError.setText("");
        purposeError.setText("");
        noteError.setText("");
        categoryError.setText("");
        tagError.setText("");
    }

    private void showErrors(EntryDraftValidator.ValidationResult result) {
        amountError.setText(result.amountError());
        dateError.setText(result.dateError());
        timeError.setText(result.timeError());
        purposeError.setText(result.purposeError());
        noteError.setText(result.noteError());
    }

    private void showSelectionErrors(List<FieldError> fieldErrors) {
        for (FieldError fieldError : fieldErrors) {
            switch (fieldError.field()) {
                case "categoryId" -> categoryError.setText(fieldError.message());
                case "tagIds" -> tagError.setText(fieldError.message());
                case "note" -> noteError.setText(fieldError.message());
                default -> { }
            }
        }
    }

    private void executeBackground(Runnable task, String rejectedMessage) {
        executeBackground(task, rejectedMessage, ignored -> { });
    }

    private void executeBackground(Runnable task, String rejectedMessage,
                                   Consumer<Boolean> completion) {
        try {
            backgroundExecutor.execute(task);
        } catch (RejectedExecutionException exception) {
            LOGGER.log(System.Logger.Level.ERROR, rejectedMessage, exception);
            finishOperation();
            submitting = false;
            updateControlAvailability();
            status.setText(rejectedMessage);
            completion.accept(false);
            operationFinished.run();
        }
    }

    private static RuntimeException logFailure(String message, RuntimeException exception) {
        LOGGER.log(System.Logger.Level.DEBUG, message, exception);
        return exception;
    }

    /** Runs after any background operation has returned to the EDT. */
    public void setOperationFinishedAction(Runnable action) {
        operationFinished = Objects.requireNonNull(action, "action");
    }

    /** Stops background work when the owning window is disposed. */
    public void dispose() {
        backgroundExecutor.shutdownNow();
    }

    private JButton createSaveButton() {
        JButton save = com.starflow.ui.component.UIComponents.primaryButton("保存账单");
        save.addActionListener(event -> submitDraft());
        return save;
    }

    private JComponent statusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        status.setFont(com.starflow.ui.theme.UiTokens.uiFont(12, java.awt.Font.PLAIN));
        status.setForeground(com.starflow.ui.theme.UiTokens.TEXT_SECONDARY);
        panel.add(status, BorderLayout.WEST);
        return panel;
    }

    private JComponent typeSelector() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        panel.add(expenseType);
        panel.add(incomeType);
        return panel;
    }

    private static void keepSingleType(JCheckBox selected, JCheckBox other) {
        if (selected.isSelected()) {
            other.setSelected(false);
        } else if (!other.isSelected()) {
            selected.setSelected(true);
        }
    }

    private BillType currentType() {
        return incomeType.isSelected() ? BillType.INCOME : BillType.EXPENSE;
    }

    private EditBaseline snapshotContent() {
        return new EditBaseline(amountField.getText().trim(), dateField.getText().trim(),
                timeField.getText().trim(), purposeField.getText().trim(), currentType(),
                selectedCategoryId, selectedTagIds(), selectedPaymentMethod,
                noteArea.getText().trim());
    }

    private static JLabel errorLabel() {
        JLabel label = new JLabel();
        label.setForeground(new java.awt.Color(170, 45, 45));
        return label;
    }

    private static int addField(JPanel form, GridBagConstraints constraints, int row,
                                String labelText, JComponent component) {
        constraints.gridwidth = 1;
        constraints.weightx = 0.0;
        constraints.gridx = 0;
        constraints.gridy = row;
        form.add(new JLabel(labelText, SwingConstants.RIGHT), constraints);

        constraints.weightx = 1.0;
        constraints.gridx = 1;
        form.add(component, constraints);
        return row + 1;
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Swing 页面必须在 EDT 上创建和更新。");
        }
    }

    private enum EntryMode {
        NEW,
        EDIT
    }

    private record CategoryChoice(Category category) {
        @Override
        public String toString() {
            return category.name() + (category.enabled() ? "" : "（已停用）")
                    + switch (category.scope()) {
                        case INCOME -> "（收入）";
                        case EXPENSE -> "（支出）";
                        case BOTH -> "（通用）";
                    };
        }
    }

    private record PaymentChoice(String label, PaymentMethod paymentMethod) {
        @Override
        public String toString() {
            return label;
        }
    }

    record DraftSnapshot(UUID submissionId, String amount, String date, String time,
                         String purpose, BillType type, UUID categoryId, List<UUID> tagIds,
                         String paymentMethod, String note) {
        DraftSnapshot {
            tagIds = List.copyOf(tagIds);
        }

        EntryDraft toEntryDraft() {
            return new EntryDraft(submissionId, type, amount, date, time, purpose, categoryId,
                    tagIds, paymentMethod, note);
        }
    }

    private record EditBaseline(String amount, String date, String time, String purpose,
                                BillType type, UUID categoryId, List<UUID> tagIds,
                                PaymentMethod paymentMethod, String note) {
        EditBaseline {
            tagIds = List.copyOf(tagIds);
        }

        boolean matches(EditBaseline other) {
            return amount.equals(other.amount)
                    && date.equals(other.date)
                    && time.equals(other.time)
                    && purpose.equals(other.purpose)
                    && type == other.type
                    && Objects.equals(categoryId, other.categoryId)
                    && new LinkedHashSet<>(tagIds).equals(new LinkedHashSet<>(other.tagIds))
                    && paymentMethod == other.paymentMethod
                    && note.equals(other.note);
        }
    }
}
