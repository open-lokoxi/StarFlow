package com.starflow.ui.entry;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.application.entry.EntryService;
import com.starflow.application.entry.UnavailableEntryService;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;

public final class EntryView extends JPanel {
    private static final String DRAFT_NOT_SAVED_MESSAGE = "当前草稿仍在页面中，尚未写入账本。";
    private static final System.Logger LOGGER = System.getLogger(EntryView.class.getName());

    private final Clock clock;
    private final JLabel amountError = errorLabel();
    private final JLabel dateError = errorLabel();
    private final JLabel timeError = errorLabel();
    private final JLabel purposeError = errorLabel();
    private final JLabel status = new JLabel(DRAFT_NOT_SAVED_MESSAGE);

    private final JTextField amountField = new JTextField();
    private final JTextField dateField = new JTextField();
    private final JTextField timeField = new JTextField();
    private final JTextField purposeField = new JTextField();
    private final JCheckBox expenseType = new JCheckBox("支出", true);
    private final JCheckBox incomeType = new JCheckBox("收入");
    private final JTextField paymentMethodField = new JTextField();
    private final JTextArea noteArea = new JTextArea(4, 30);
    private final EntryService entryService;
    private final EntryDraftService draftService;
    private final ExecutorService backgroundExecutor;
    private final JButton saveButton;
    private final JButton validateButton = new JButton("检查草稿");
    private final JButton retryCleanupButton = new JButton("重试清理已提交草稿");
    private final List<JComponent> editableControls;

    private String savedDate = "";
    private BillType savedType = BillType.EXPENSE;
    private UUID submissionId = UUID.randomUUID();
    private UUID categoryId;
    private List<UUID> tagIds = List.of();
    private boolean persistedDraftPresent;
    private boolean draftLoadFailed;
    private boolean cleanupPending;
    private volatile boolean busy;
    private volatile boolean submitting;
    private Runnable operationFinished = () -> { };

    public EntryView(Clock clock) {
        this(clock, new UnavailableEntryService(), null);
    }

    public EntryView(Clock clock, EntryService entryService) {
        this(clock, entryService, null);
    }

    public EntryView(Clock clock, EntryService entryService, EntryDraftService draftService) {
        this(clock, entryService, draftService, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-entry-background");
            thread.setDaemon(true);
            return thread;
        }));
    }

    EntryView(Clock clock, EntryService entryService, EntryDraftService draftService,
              ExecutorService backgroundExecutor) {
        super(new BorderLayout(0, 16));
        this.clock = Objects.requireNonNull(clock, "clock");
        this.entryService = Objects.requireNonNull(entryService, "entryService");
        this.draftService = draftService;
        this.backgroundExecutor = Objects.requireNonNull(backgroundExecutor, "backgroundExecutor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        saveButton = createSaveButton();
        validateButton.addActionListener(event -> validateDraftInView());
        retryCleanupButton.setEnabled(false);
        retryCleanupButton.addActionListener(event -> retryCommittedDraftCleanup());

        add(header(), BorderLayout.NORTH);
        add(body(), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
        editableControls = List.of(amountField, dateField, timeField, purposeField,
                expenseType, incomeType, paymentMethodField, noteArea, saveButton, validateButton);
    }

    public boolean hasDirtyDraft() {
        requireEventDispatchThread();
        return !amountField.getText().isBlank()
                || !dateField.getText().trim().equals(savedDate)
                || !timeField.getText().isBlank()
                || !purposeField.getText().isBlank()
                || currentType() != savedType
                || !paymentMethodField.getText().isBlank()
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

    DraftSnapshot snapshotDraft() {
        requireEventDispatchThread();
        return new DraftSnapshot(submissionId, amountField.getText(), dateField.getText(),
                timeField.getText(), purposeField.getText(), currentType(), categoryId, tagIds,
                paymentMethodField.getText(), noteArea.getText());
    }

    void restoreDraft(DraftSnapshot draft) {
        requireEventDispatchThread();
        Objects.requireNonNull(draft, "draft");
        submissionId = draft.submissionId();
        amountField.setText(draft.amount());
        dateField.setText(draft.date());
        timeField.setText(draft.time());
        purposeField.setText(draft.purpose());
        boolean expense = draft.type() != BillType.INCOME;
        expenseType.setSelected(expense);
        incomeType.setSelected(!expense);
        paymentMethodField.setText(draft.paymentMethod());
        noteArea.setText(draft.note());
        categoryId = draft.categoryId();
        tagIds = List.copyOf(draft.tagIds());
        persistedDraftPresent = true;
        status.setText("草稿已恢复；尚未写入账本。");
    }

    /** Loads the saved draft on the background executor and applies it on the EDT. */
    public void loadPersistedDraft() {
        requireEventDispatchThread();
        if (draftService == null || busy) {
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
        if (busy || cleanupPending) {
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
        if (busy || cleanupPending) {
            completion.accept(false);
            return;
        }
        if (draftService == null) {
            resetForm();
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

    public boolean isBusy() {
        return busy;
    }

    public boolean isSubmitting() {
        return submitting;
    }

    boolean isSaveEnabled() {
        return saveButton.isEnabled();
    }

    record DraftSnapshot(UUID submissionId, String amount, String date, String time, String purpose,
                         BillType type, UUID categoryId, List<UUID> tagIds,
                         String paymentMethod, String note) {
        EntryDraft toEntryDraft() {
            return new EntryDraft(submissionId, type, amount, date, time, purpose, categoryId,
                    tagIds, paymentMethod, note);
        }
    }

    private void validateDraftInView() {
        requireEventDispatchThread();
        EntryDraftValidator.ValidationResult result = validateDraft();
        showErrors(result);
        status.setText(result.isValid()
                ? "字段检查已通过；当前草稿仍在页面中。"
                : "请先修正标记的字段；当前草稿仍在页面中。");
    }

    private JComponent header() {
        JPanel header = new JPanel(new BorderLayout(0, 4));
        JLabel title = new JLabel("记一笔");
        title.setFont(title.getFont().deriveFont(title.getFont().getSize2D() + 8));
        header.add(title, BorderLayout.NORTH);
        header.add(new JLabel("手动记账草稿；分类和标签选择待页面接入。"), BorderLayout.CENTER);
        return header;
    }

    private JComponent body() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(4, 4, 4, 4);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1.0;

        int row = 0;
        row = addField(form, constraints, row, "收支类型", typeSelector());
        row = addField(form, constraints, row, "金额（元）", amountField);
        row = addField(form, constraints, row, "", amountError);
        row = addField(form, constraints, row, "日期（yyyy-MM-dd）", dateField);
        row = addField(form, constraints, row, "", dateError);
        row = addField(form, constraints, row, "时间（可选，HH:mm:ss）", timeField);
        row = addField(form, constraints, row, "", timeError);
        row = addField(form, constraints, row, "用途", purposeField);
        row = addField(form, constraints, row, "", purposeError);
        row = addField(form, constraints, row, "分类", placeholder("等待分类数据；当前不提供可选分类。"));
        row = addField(form, constraints, row, "标签", placeholder("等待标签数据；当前不提供可选标签。"));
        row = addField(form, constraints, row, "支付方式", paymentMethodField);
        row = addField(form, constraints, row, "备注", new JScrollPane(noteArea));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton manageMetadata = new JButton("管理分类和标签");
        manageMetadata.setEnabled(false);
        manageMetadata.setToolTipText("分类/标签管理页面待接入。");
        actions.add(manageMetadata);
        actions.add(validateButton);
        actions.add(saveButton);
        actions.add(retryCleanupButton);

        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.gridwidth = 2;
        form.add(actions, constraints);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(form, BorderLayout.NORTH);
        JScrollPane scrollPane = new JScrollPane(wrapper);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return scrollPane;
    }

    private void submitDraft() {
        requireEventDispatchThread();
        if (busy || cleanupPending) {
            return;
        }
        EntryDraftValidator.ValidationResult validation = validateDraft();
        showErrors(validation);
        if (!validation.isValid()) {
            status.setText("请先修正标记的字段；当前草稿仍在页面中。");
            return;
        }

        EntryDraft draft = currentEntryDraft();
        submitting = true;
        startOperation("正在保存账单；保存完成前不会重复提交。");
        executeBackground(() -> {
            Result<EntryService.EntrySubmission> submission;
            try {
                submission = entryService.submit(draft);
                if (submission == null) {
                    throw new IllegalStateException("EntryService returned null");
                }
            } catch (RuntimeException exception) {
                logFailure("Entry submission service failed.", exception);
                submission = new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                        "保存服务异常；当前草稿仍保留。", List.of(), null, null, exception);
            }

            RuntimeException cleanupFailure = null;
            if (submission instanceof Result.Success<EntryService.EntrySubmission>
                    && draftService != null) {
                try {
                    draftService.clear();
                } catch (RuntimeException exception) {
                    cleanupFailure = logFailure("Bill was saved but its entry draft could not be cleared.",
                            exception);
                }
            }
            Result<EntryService.EntrySubmission> result = submission;
            RuntimeException cleanupError = cleanupFailure;
            SwingUtilities.invokeLater(() -> applySubmissionResult(result, cleanupError));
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
            draftLoadFailed = false;
            restoreDraft(new DraftSnapshot(draft.submissionId(), draft.amount(), draft.date(),
                    draft.time(), draft.purpose(), draft.type(), draft.categoryId(), draft.tagIds(),
                    draft.paymentMethod(), draft.note()));
            status.setText("已恢复上次明确保存的草稿；草稿尚未成为账单。");
        } else {
            persistedDraftPresent = false;
            draftLoadFailed = false;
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
            resetForm();
            status.setText("草稿已清理。");
        } else {
            status.setText("草稿清理失败：" + failure.getMessage() + " 当前仍留在记账页。");
        }
        completion.accept(failure == null);
        operationFinished.run();
    }

    private void applySubmissionResult(Result<EntryService.EntrySubmission> submission,
                                       RuntimeException cleanupFailure) {
        requireEventDispatchThread();
        submitting = false;
        finishOperation();
        if (submission instanceof Result.Success<EntryService.EntrySubmission>) {
            if (cleanupFailure != null) {
                cleanupPending = true;
                persistedDraftPresent = true;
                updateControlAvailability();
                status.setText("账单已保存，但草稿清理失败：" + cleanupFailure.getMessage()
                        + " 请重试清理后再离开。");
                operationFinished.run();
                return;
            }
            persistedDraftPresent = false;
            draftLoadFailed = false;
            clearAfterBillSuccess();
            status.setText("账单已保存。");
            operationFinished.run();
            return;
        }
        Result.Failure<EntryService.EntrySubmission> failure =
                (Result.Failure<EntryService.EntrySubmission>) submission;
        if (failure.code() == ErrorCode.VALIDATION_ERROR) {
            showErrors(EntryDraftValidator.fromFailure(failure));
        }
        status.setText(failure.message() + " 当前草稿仍保留。");
        operationFinished.run();
    }

    private EntryDraftValidator.ValidationResult validateDraft() {
        return EntryDraftValidator.validate(amountField.getText(), dateField.getText(),
                timeField.getText(), purposeField.getText(), clock);
    }

    private EntryDraft currentEntryDraft() {
        return new EntryDraft(submissionId, currentType(), amountField.getText().trim(),
                dateField.getText().trim(), timeField.getText().trim(),
                purposeField.getText().trim(), categoryId, tagIds,
                paymentMethodField.getText().trim(), noteArea.getText().trim());
    }

    private void resetForm() {
        amountField.setText("");
        dateField.setText("");
        timeField.setText("");
        purposeField.setText("");
        paymentMethodField.setText("");
        noteArea.setText("");
        expenseType.setSelected(true);
        incomeType.setSelected(false);
        savedDate = "";
        savedType = BillType.EXPENSE;
        submissionId = UUID.randomUUID();
        categoryId = null;
        tagIds = List.of();
        amountError.setText("");
        dateError.setText("");
        timeError.setText("");
        purposeError.setText("");
    }

    private void clearAfterBillSuccess() {
        String date = dateField.getText().trim();
        BillType type = currentType();
        amountField.setText("");
        timeField.setText("");
        purposeField.setText("");
        paymentMethodField.setText("");
        noteArea.setText("");
        savedDate = date;
        savedType = type;
        submissionId = UUID.randomUUID();
        categoryId = null;
        tagIds = List.of();
        amountError.setText("");
        dateError.setText("");
        timeError.setText("");
        purposeError.setText("");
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
        retryCleanupButton.setEnabled(!busy && cleanupPending);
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

    private void setFormEnabled(boolean enabled) {
        for (JComponent control : editableControls) {
            control.setEnabled(enabled);
        }
    }

    private void showErrors(EntryDraftValidator.ValidationResult result) {
        amountError.setText(result.amountError());
        dateError.setText(result.dateError());
        timeError.setText(result.timeError());
        purposeError.setText(result.purposeError());
    }

    /** Stops background work when the owning window is disposed. */
    public void dispose() {
        backgroundExecutor.shutdownNow();
    }

    private JButton createSaveButton() {
        JButton save = new JButton("保存账单");
        save.addActionListener(event -> submitDraft());
        return save;
    }

    private JComponent statusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        panel.add(status, BorderLayout.WEST);
        return panel;
    }

    private JComponent typeSelector() {
        expenseType.addActionListener(event -> keepSingleType(expenseType, incomeType));
        incomeType.addActionListener(event -> keepSingleType(incomeType, expenseType));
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

    private static JComponent placeholder(String text) {
        JLabel label = new JLabel(text);
        label.setEnabled(false);
        return label;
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
}
