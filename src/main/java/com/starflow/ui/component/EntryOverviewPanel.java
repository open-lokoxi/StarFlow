package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.query.BillView;
import com.starflow.application.statistics.EntryOverviewView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.validation.Money;
import com.starflow.ui.theme.UiTokens;

/** 记一笔右侧上下文栏：本月概览、月度趋势与最近 4 条。 */
public final class EntryOverviewPanel extends JPanel {
    private final JLabel monthTitle = new JLabel();
    private final JLabel expense = new JLabel();
    private final JLabel income = new JLabel();
    private final JLabel balance = new JLabel();
    private final JPanel recent = new JPanel();
    private final MiniTrend trend = new MiniTrend();
    private Runnable viewAllAction = () -> { };
    private java.util.function.Consumer<UUID> editAction = ignored -> { };

    public EntryOverviewPanel() {
        super();
        setOpaque(true);
        setBackground(UiTokens.ELEVATED_BG);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(16, 16, 16, 16)));
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setPreferredSize(new Dimension(280, 620));
        monthTitle.setFont(UiTokens.uiFont(16, Font.BOLD));
        add(monthTitle);
        add(Box.createVerticalStrut(10));
        add(expense);
        add(income);
        add(balance);
        add(Box.createVerticalStrut(16));
        JLabel trendTitle = new JLabel("月度趋势");
        trendTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        add(trendTitle);
        add(Box.createVerticalStrut(6));
        trend.setPreferredSize(new Dimension(250, 70));
        add(trend);
        add(Box.createVerticalStrut(16));
        JPanel recentHeader = new JPanel(new BorderLayout());
        recentHeader.setOpaque(false);
        JLabel recentTitle = new JLabel("最近账单");
        recentTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        recentHeader.add(recentTitle, BorderLayout.WEST);
        JButton all = new JButton("查看全部");
        all.setContentAreaFilled(false);
        all.setBorder(BorderFactory.createEmptyBorder());
        all.setForeground(UiTokens.BRAND);
        all.addActionListener(event -> viewAllAction.run());
        recentHeader.add(all, BorderLayout.EAST);
        add(recentHeader);
        recent.setOpaque(false);
        recent.setLayout(new BoxLayout(recent, BoxLayout.Y_AXIS));
        add(recent);
        add(Box.createVerticalGlue());
    }

    public void render(EntryOverviewView view) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("右栏概览必须在 EDT 更新。");
        }
        recent.removeAll();
        if (view == null) {
            monthTitle.setText("暂无概览");
            expense.setText("本月支出  ¥0.00");
            income.setText("收入      ¥0.00");
            balance.setText("结余      ¥0.00");
            trend.setValues(List.of());
            recent.revalidate();
            recent.repaint();
            return;
        }
        monthTitle.setText(view.month() + " 月概览    " + view.year());
        expense.setText("本月支出  ¥" + Money.formatCent(view.currentMonthSummary().expenseCent()));
        income.setText("收入      ¥" + Money.formatCent(view.currentMonthSummary().incomeCent()));
        balance.setText("结余      ¥" + Money.formatCent(view.currentMonthSummary().balanceCent()));
        trend.setValues(view.monthlyExpenseCents12());
        for (BillView bill : view.recentBills()) {
            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
            JLabel purpose = new JLabel(bill.merchantOrPurpose());
            purpose.setToolTipText(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                    .format(bill.occurredAt()));
            JLabel amount = new JLabel((bill.type() == BillType.INCOME ? "+" : "-")
                    + "¥" + Money.formatCent(bill.amountCent()));
            amount.setForeground(bill.type() == BillType.INCOME ? UiTokens.INCOME : UiTokens.EXPENSE);
            JButton edit = new JButton("编辑");
            edit.setVisible(false);
            edit.addActionListener(event -> editAction.accept(bill.id()));
            row.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent event) {
                    row.setOpaque(true);
                    row.setBackground(UiTokens.BRAND_SUBTLE);
                    edit.setVisible(true);
                    row.revalidate();
                }
                @Override public void mouseExited(java.awt.event.MouseEvent event) {
                    row.setOpaque(false);
                    edit.setVisible(false);
                    row.revalidate();
                }
            });
            row.add(purpose, BorderLayout.WEST);
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            right.setOpaque(false);
            right.add(edit);
            right.add(amount);
            row.add(right, BorderLayout.EAST);
            recent.add(row);
        }
        if (view.recentBills().isEmpty()) {
            JLabel empty = new JLabel("还没有最近账单");
            empty.setForeground(UiTokens.TEXT_TERTIARY);
            recent.add(empty);
        }
        recent.revalidate();
        recent.repaint();
        revalidate();
        repaint();
    }

    public void setViewAllAction(Runnable action) {
        viewAllAction = java.util.Objects.requireNonNull(action);
    }

    public void setEditAction(java.util.function.Consumer<UUID> action) {
        editAction = java.util.Objects.requireNonNull(action);
    }

    private static final class MiniTrend extends JPanel {
        private List<Long> values = List.of();
        private MiniTrend() { setOpaque(false); }
        private void setValues(List<Long> values) { this.values = List.copyOf(values); repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (values.isEmpty()) return;
                long max = Math.max(1, values.stream().mapToLong(Long::longValue).max().orElse(0));
                int width = Math.max(6, getWidth() / 12);
                for (int i = 0; i < values.size(); i++) {
                    int height = (int) Math.round((getHeight() - 8) * (double) values.get(i) / max);
                    if (values.get(i) == 0) height = 2;
                    g.setColor(values.get(i) == 0 ? new Color(0xD8DAE0) : UiTokens.EXPENSE);
                    g.fillRoundRect(i * width + 1, getHeight() - height,
                            Math.max(3, width - 3), height, 2, 2);
                }
            } finally { g.dispose(); }
        }
    }
}
