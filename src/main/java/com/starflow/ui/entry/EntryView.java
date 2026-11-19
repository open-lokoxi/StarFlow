package com.starflow.ui.entry;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.Clock;
import java.time.LocalDate;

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

public final class EntryView extends JPanel {
    private static final String DRAFT_NOT_SAVED_MESSAGE = "当前草稿仅保存在本页，尚未写入账本。";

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

    public EntryView(Clock clock) {
        super(new BorderLayout(0, 16));
        this.clock = clock;
        requireEventDispatchThread();
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

        add(header(), BorderLayout.NORTH);
        add(body(), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
    }

    public boolean hasDirtyDraft() {
        return !amountField.getText().isBlank()
                || !purposeField.getText().isBlank()
                || !paymentMethodField.getText().isBlank()
                || !noteArea.getText().isBlank();
    }

    private void validateAndKeepDraft() {
        requireEventDispatchThread();
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                amountField.getText(), dateField.getText(), timeField.getText(),
                purposeField.getText(), clock);
        amountError.setText(result.amountError());
        dateError.setText(result.dateError());
        timeError.setText(result.timeError());
        purposeError.setText(result.purposeError());
        status.setText(result.isValid()
                ? "字段检查已通过；保存服务尚未接入，当前草稿不会写入账本。"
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
        JButton validate = new JButton("检查草稿");
        validate.addActionListener(event -> validateAndKeepDraft());
        JButton save = new JButton("保存账单");
        save.addActionListener(event -> status.setText(
                "保存服务尚未接入；当前草稿仍保留，未写入账本。"));
        actions.add(manageMetadata);
        actions.add(validate);
        actions.add(save);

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
