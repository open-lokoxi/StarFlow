package com.starflow.ui.entry;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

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

import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.entry.UnavailableEntryService;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.application.persistence.StorageException;

public final class EntryView extends JPanel {
    private static final String DRAFT_NOT_SAVED_MESSAGE = "当前草稿仍在页面中，尚未写入账本。";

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
    private final EntryDraftStore draftStore;
    private final ExecutorService submissionExecutor;
    private final JButton saveButton;
    private final JButton validateButton = new JButton("检查草稿");

    private String savedDate = "";
    private BillType savedType = BillType.EXPENSE;
    private volatile boolean submitting;
    private Runnable submissionFinished = () -> { };

    public EntryView(Clock clock) {
        this(clock, new UnavailableEntryService());
    }

    public EntryView(Clock clock, EntryService entryService) {
        this(clock, entryService, null, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-entry-submit");
            thread.setDaemon(true);
            return thread;
        }));
    }

    public EntryView(Clock clock, EntryService entryService, EntryDraftStore draftStore) {
        this(clock, entryService, draftStore, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-entry-submit");
            thread.setDaemon(true);
            return thread;
        }));
    }

    EntryView(Clock clock, EntryService entryService, EntryDraftStore draftStore,
              ExecutorService submissionExecutor) {
        super(new BorderLayout(0, 16));
        this.clock = Objects.requireNonNull(clock, "clock");
        this.entryService = Objects.requireNonNull(entryService, "entryService");
        this.draftStore = draftStore;
        this.submissionExecutor = Objects.requireNonNull(submissionExecutor, "submissionExecutor");
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        saveButton = createSaveButton();
        validateButton.addActionListener(event -> validateAndKeepDraft());

        add(header(), BorderLayout.NORTH);
        add(body(), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
    }

    /**
     * 用户明确保存草稿时写入独立草稿文件；离开或退出前由窗口调用。
     */
    public boolean keepDraft() {
        requireEventDispatchThread();
        if (!hasDirtyDraft()) {
            return true;
        }
        if (draftStore == null) {
            status.setText("草稿已保留在页面中；尚未写入账本。");
            return true;
        }
        try {
            draftStore.save(snapshotDraft().toEntryDraft());
        } catch (StorageException exception) {
            status.setText("草稿保存失败：" + exception.getMessage() + " 请重试或继续编辑。");
            return false;
        }
        status.setText("草稿已保存，可在下次启动时继续。");
        return true;
    }

    public boolean hasDirtyDraft() {
        return !amountField.getText().isBlank()
                || !dateField.getText().trim().equals(savedDate)
                || !timeField.getText().isBlank()
                || !purposeField.getText().isBlank()
                || currentType() != savedType
                || !paymentMethodField.getText().isBlank()
                || !noteArea.getText().isBlank();
    }

    DraftSnapshot snapshotDraft() {
        requireEventDispatchThread();
        return new DraftSnapshot(
                amountField.getText(),
                dateField.getText(),
                timeField.getText(),
                purposeField.getText(),
                currentType(),
                paymentMethodField.getText(),
                noteArea.getText());
    }

    void restoreDraft(DraftSnapshot draft) {
        requireEventDispatchThread();
        Objects.requireNonNull(draft, "draft");
        amountField.setText(draft.amount());
        dateField.setText(draft.date());
        timeField.setText(draft.time());
        purposeField.setText(draft.purpose());
        boolean expense = draft.type() != BillType.INCOME;
        expenseType.setSelected(expense);
        incomeType.setSelected(!expense);
        paymentMethodField.setText(draft.paymentMethod());
        noteArea.setText(draft.note());
        status.setText("草稿已恢复；尚未写入账本。");
    }

    /**
     * 启动时恢复已长期保存的草稿；读取失败保留页面为空并提示。
     */
    public void loadPersistedDraft() {
        requireEventDispatchThread();
        if (draftStore == null) {
            return;
        }
        EntryService.EntryDraft draft;
        try {
            draft = draftStore.load();
        } catch (StorageException exception) {
            status.setText("草稿读取失败：" + exception.getMessage() + " 当前页面为空。");
            return;
        }
        if (draft == null) {
            return;
        }
        restoreDraft(new DraftSnapshot(draft.amount(), draft.date(), draft.time(),
                draft.purpose(), draft.type(), draft.paymentMethod(), draft.note()));
        status.setText("已恢复上次保存的草稿；尚未写入账本。");
    }

    /**
     * 放弃当前草稿并删除已持久化的草稿；只在用户明确确认放弃时调用。
     *
     * @return true 表示页面和草稿文件均已清理；false 表示删除草稿文件失败，不能假装放弃成功。
     */
    public boolean discardDraft() {
        requireEventDispatchThread();
        try {
            clearPersistedDraft();
        } catch (StorageException exception) {
            status.setText("草稿删除失败：" + exception.getMessage() + " 请重试或继续编辑。");
            return false;
        }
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
        amountError.setText("");
        dateError.setText("");
        timeError.setText("");
        purposeError.setText("");
        status.setText("草稿已丢弃。");
        return true;
    }

    public boolean isSubmitting() {
        return submitting;
    }

    boolean isSaveEnabled() {
        return saveButton.isEnabled();
    }

    record DraftSnapshot(String amount, String date, String time, String purpose,
                         BillType type, String paymentMethod, String note) {
        EntryService.EntryDraft toEntryDraft() {
            return new EntryService.EntryDraft(type, amount, date, time, purpose,
                    paymentMethod, note);
        }
    }

    private void validateAndKeepDraft() {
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
        header.add(new JLabel("手动记账草稿；业务保存服务待接入。"), BorderLayout.CENTER);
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
        manageMetadata.setToolTipText("分类/标签管理将在元数据服务接入后开放。");
        actions.add(manageMetadata);
        actions.add(validateButton);
        actions.add(saveButton);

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
        if (submitting) {
            return;
        }
        EntryDraftValidator.ValidationResult result = validateDraft();
        showErrors(result);
        if (!result.isValid()) {
            status.setText("请先修正标记的字段；当前草稿仍在页面中。");
            return;
        }

        EntryService.EntryDraft draft = currentEntryDraft();
        submitting = true;
        setFormEnabled(false);
        status.setText("正在保存账单；保存完成前不会重复提交。");

        try {
            submissionExecutor.execute(() -> {
                Result<EntryService.EntrySubmission> submission;
                try {
                    submission = entryService.submit(draft);
                } catch (RuntimeException exception) {
                    submission = Result.Failure.of(ErrorCode.INTERNAL_ERROR,
                            "保存服务异常；当前草稿仍保留。");
                }
                Result<EntryService.EntrySubmission> resultToShow = submission;
                SwingUtilities.invokeLater(() -> applySubmissionResult(resultToShow));
            });
        } catch (RejectedExecutionException exception) {
            submitting = false;
            setFormEnabled(true);
            status.setText("保存服务暂时不可用；当前草稿仍保留。");
            submissionFinished.run();
        }
    }

    private EntryDraftValidator.ValidationResult validateDraft() {
        return EntryDraftValidator.validate(
                amountField.getText(), dateField.getText(), timeField.getText(),
                purposeField.getText(), clock);
    }

    private EntryService.EntryDraft currentEntryDraft() {
        return new EntryService.EntryDraft(
                currentType(), amountField.getText().trim(), dateField.getText().trim(),
                timeField.getText().trim(),
                purposeField.getText().trim(), paymentMethodField.getText().trim(),
                noteArea.getText().trim());
    }

    private void applySubmissionResult(Result<EntryService.EntrySubmission> submission) {
        requireEventDispatchThread();
        submitting = false;
        setFormEnabled(true);
        if (submission instanceof Result.Success<EntryService.EntrySubmission>) {
            try {
                clearPersistedDraft();
            } catch (StorageException exception) {
                status.setText("账单已保存，但旧草稿清理失败：" + exception.getMessage());
                submissionFinished.run();
                return;
            }
            savedDate = dateField.getText().trim();
            savedType = currentType();
            amountField.setText("");
            timeField.setText("");
            purposeField.setText("");
            paymentMethodField.setText("");
            noteArea.setText("");
            status.setText("账单已保存。");
            submissionFinished.run();
            return;
        }
        Result.Failure<EntryService.EntrySubmission> failure =
                (Result.Failure<EntryService.EntrySubmission>) submission;
        if (failure.code() == ErrorCode.VALIDATION_ERROR) {
            showErrors(EntryDraftValidator.fromFailure(failure));
        }
        status.setText(failure.message() + " 当前草稿仍保留。");
        submissionFinished.run();
    }

    private void clearPersistedDraft() {
        if (draftStore != null) {
            draftStore.clear();
        }
    }

    /**
     * 保存完成或失败后切回 EDT 执行；仅用于等待中的退出流程。
     */
    public void setSubmissionFinishedAction(Runnable action) {
        submissionFinished = Objects.requireNonNull(action, "action");
    }

    private BillType currentType() {
        return incomeType.isSelected() ? BillType.INCOME : BillType.EXPENSE;
    }

    private void setFormEnabled(boolean enabled) {
        saveButton.setEnabled(enabled);
        validateButton.setEnabled(enabled);
    }

    private void showErrors(EntryDraftValidator.ValidationResult result) {
        amountError.setText(result.amountError());
        dateError.setText(result.dateError());
        timeError.setText(result.timeError());
        purposeError.setText(result.purposeError());
    }

    /**
     * 页面销毁时停止提交线程；仅供窗口生命周期调用。
     */
    public void dispose() {
        submissionExecutor.shutdownNow();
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

    private static JLabel placeholder(String text) {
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
