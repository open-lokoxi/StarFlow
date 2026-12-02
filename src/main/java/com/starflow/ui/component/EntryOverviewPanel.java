package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.query.BillView;
import com.starflow.application.statistics.EntryOverviewView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.validation.Money;
import com.starflow.ui.theme.UiTokens;

/** 记一笔右侧上下文栏：三张堆叠圆角白卡（本月概览、12个月迷你趋势、最近 4 条账单）。 */
public final class EntryOverviewPanel extends JPanel {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("MM-dd");

    private final JLabel monthTitle = new JLabel("本月概览");
    private final JLabel yearMeta = new JLabel("");
    private final JLabel expenseValue = new JLabel("¥0.00");
    private final JLabel incomeValue = new JLabel("¥0.00");
    private final JLabel balanceValue = new JLabel("¥0.00");
    private final MiniTrend trend = new MiniTrend();
    private final JPanel recent = new JPanel();
    private Runnable viewAllAction = () -> { };
    private Consumer<UUID> editAction = ignored -> { };

    public EntryOverviewPanel() {
        super();
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

        add(summaryCard());
        add(Box.createVerticalStrut(14));
        add(trendCard());
        add(Box.createVerticalStrut(14));
        add(recentCard());
        add(Box.createVerticalGlue());
    }

    private JPanel summaryCard() {
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 12), 15, 16);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 178));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        monthTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        monthTitle.setForeground(UiTokens.TEXT_PRIMARY);
        yearMeta.setFont(UiTokens.numberFont(12, Font.PLAIN));
        yearMeta.setForeground(UiTokens.TEXT_TERTIARY);
        header.add(monthTitle, BorderLayout.WEST);
        header.add(yearMeta, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        JPanel mainStat = new JPanel(new BorderLayout(0, 2));
        mainStat.setOpaque(false);
        JLabel expLabel = new JLabel("本月支出");
        expLabel.setFont(UiTokens.uiFont(12, Font.PLAIN));
        expLabel.setForeground(UiTokens.TEXT_SECONDARY);
        expenseValue.setFont(UiTokens.numberFont(26, Font.BOLD));
        expenseValue.setForeground(UiTokens.TEXT_PRIMARY);
        mainStat.add(expLabel, BorderLayout.NORTH);
        mainStat.add(expenseValue, BorderLayout.CENTER);
        card.add(mainStat, BorderLayout.CENTER);

        JPanel subRow = new JPanel(new GridLayout(1, 2, 12, 0));
        subRow.setOpaque(false);
        subRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));

        JPanel incCol = new JPanel(new BorderLayout(0, 2));
        incCol.setOpaque(false);
        JLabel incLabel = new JLabel("收入");
        incLabel.setFont(UiTokens.uiFont(11, Font.PLAIN));
        incLabel.setForeground(UiTokens.TEXT_TERTIARY);
        incomeValue.setFont(UiTokens.numberFont(14, Font.BOLD));
        incomeValue.setForeground(UiTokens.INCOME);
        incCol.add(incLabel, BorderLayout.NORTH);
        incCol.add(incomeValue, BorderLayout.CENTER);

        JPanel balCol = new JPanel(new BorderLayout(0, 2));
        balCol.setOpaque(false);
        JLabel balLabel = new JLabel("结余");
        balLabel.setFont(UiTokens.uiFont(11, Font.PLAIN));
        balLabel.setForeground(UiTokens.TEXT_TERTIARY);
        balanceValue.setFont(UiTokens.numberFont(14, Font.BOLD));
        balanceValue.setForeground(UiTokens.TEXT_PRIMARY);
        balCol.add(balLabel, BorderLayout.NORTH);
        balCol.add(balanceValue, BorderLayout.CENTER);

        subRow.add(incCol);
        subRow.add(balCol);
        card.add(subRow, BorderLayout.SOUTH);
        return card;
    }

    private JPanel trendCard() {
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 10), 15, 16);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 128));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel trendTitle = new JLabel("月度趋势");
        trendTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        trendTitle.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel unit = new JLabel("12 个月支出");
        unit.setFont(UiTokens.uiFont(11, Font.PLAIN));
        unit.setForeground(UiTokens.TEXT_TERTIARY);
        header.add(trendTitle, BorderLayout.WEST);
        header.add(unit, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        trend.setPreferredSize(new Dimension(256, 70));
        card.add(trend, BorderLayout.CENTER);
        return card;
    }

    private JPanel recentCard() {
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 10), 15, 16);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel recentHeader = new JPanel(new BorderLayout());
        recentHeader.setOpaque(false);
        JLabel recentTitle = new JLabel("最近账单");
        recentTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        recentTitle.setForeground(UiTokens.TEXT_PRIMARY);
        recentHeader.add(recentTitle, BorderLayout.WEST);

        JButton all = new JButton("查看全部");
        UIComponents.styleLinkButton(all);
        all.addActionListener(event -> viewAllAction.run());
        recentHeader.add(all, BorderLayout.EAST);
        card.add(recentHeader, BorderLayout.NORTH);

        recent.setOpaque(false);
        recent.setLayout(new BoxLayout(recent, BoxLayout.Y_AXIS));
        card.add(recent, BorderLayout.CENTER);
        return card;
    }

    public void render(EntryOverviewView view) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("右栏概览必须在 EDT 更新。");
        }
        recent.removeAll();
        if (view == null) {
            monthTitle.setText("暂无概览");
            yearMeta.setText("");
            expenseValue.setText("¥0.00");
            incomeValue.setText("¥0.00");
            balanceValue.setText("¥0.00");
            trend.setData(List.of(), -1);
            addEmptyRecent();
            refreshLayout();
            return;
        }
        monthTitle.setText(view.month() + " 月概览");
        yearMeta.setText(String.valueOf(view.year()));
        expenseValue.setText("¥" + Money.formatCent(view.currentMonthSummary().expenseCent()));
        incomeValue.setText("¥" + Money.formatCent(view.currentMonthSummary().incomeCent()));
        balanceValue.setText("¥" + Money.formatCent(view.currentMonthSummary().balanceCent()));
        trend.setData(view.monthlyExpenseCents12(), view.month() - 1);

        for (BillView bill : view.recentBills()) {
            recent.add(createRecentRow(bill));
            recent.add(Box.createVerticalStrut(4));
        }
        if (view.recentBills().isEmpty()) {
            addEmptyRecent();
        }
        refreshLayout();
    }

    private void addEmptyRecent() {
        JLabel empty = new JLabel("还没有最近账单", SwingConstants.CENTER);
        empty.setFont(UiTokens.uiFont(12, Font.PLAIN));
        empty.setForeground(UiTokens.TEXT_TERTIARY);
        empty.setBorder(BorderFactory.createEmptyBorder(18, 0, 18, 0));
        empty.setAlignmentX(Component.LEFT_ALIGNMENT);
        recent.add(empty);
    }

    private JPanel createRecentRow(BillView bill) {
        UIComponents.RoundedPanel row = new UIComponents.RoundedPanel(
                new BorderLayout(8, 0), 11, new Color(0, 0, 0, 0), null, false);
        row.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel left = new JPanel(new BorderLayout(0, 2));
        left.setOpaque(false);
        JLabel purpose = new JLabel(bill.merchantOrPurpose());
        purpose.setFont(UiTokens.uiFont(13, Font.BOLD));
        purpose.setForeground(UiTokens.TEXT_PRIMARY);
        String timeText = bill.timePrecision() == TimePrecision.DATE
                ? DATE_FORMAT.format(bill.occurredAt()) + " · " + bill.categoryName()
                : TIME_FORMAT.format(bill.occurredAt()) + " · " + bill.categoryName();
        JLabel meta = new JLabel(timeText);
        meta.setFont(UiTokens.uiFont(11, Font.PLAIN));
        meta.setForeground(UiTokens.TEXT_TERTIARY);
        left.add(purpose, BorderLayout.NORTH);
        left.add(meta, BorderLayout.SOUTH);

        JLabel amount = new JLabel((bill.type() == BillType.INCOME ? "+" : "-")
                + "¥" + Money.formatCent(bill.amountCent()));
        amount.setFont(UiTokens.numberFont(13, Font.BOLD));
        amount.setForeground(bill.type() == BillType.INCOME ? UiTokens.INCOME : UiTokens.EXPENSE);

        JButton edit = new JButton("编辑");
        UIComponents.styleSoftButton(edit);
        edit.setFont(UiTokens.uiFont(11, Font.BOLD));
        edit.setMargin(new Insets(2, 8, 2, 8));
        edit.setVisible(false);
        edit.addActionListener(event -> editAction.accept(bill.id()));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(edit);
        right.add(amount);

        row.add(left, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);

        java.awt.event.MouseAdapter hover = new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent event) {
                row.setFillColor(UiTokens.BRAND_SUBTLE);
                row.setBorderColor(UiTokens.BRAND_BORDER);
                edit.setVisible(true);
                row.revalidate();
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent event) {
                if (!row.getBounds().contains(SwingUtilities.convertPoint(
                        event.getComponent(), event.getPoint(), row.getParent()))) {
                    row.setFillColor(new Color(0, 0, 0, 0));
                    row.setBorderColor(null);
                    edit.setVisible(false);
                    row.revalidate();
                }
            }

            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                editAction.accept(bill.id());
            }
        };
        row.addMouseListener(hover);
        left.addMouseListener(hover);
        return row;
    }

    private void refreshLayout() {
        recent.revalidate();
        recent.repaint();
        revalidate();
        repaint();
    }

    public void setViewAllAction(Runnable action) {
        viewAllAction = Objects.requireNonNull(action);
    }

    public void setEditAction(Consumer<UUID> action) {
        editAction = Objects.requireNonNull(action);
    }

    private static final class MiniTrend extends JPanel {
        private List<Long> values = List.of();
        private int currentIndex = -1;

        private MiniTrend() {
            setOpaque(false);
        }

        private void setData(List<Long> values, int currentIndex) {
            this.values = List.copyOf(values);
            this.currentIndex = currentIndex;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int count = values.isEmpty() ? 12 : values.size();
                long max = Math.max(1, values.stream().mapToLong(Long::longValue).max().orElse(0));
                int labelHeight = 16;
                int barAreaHeight = Math.max(12, getHeight() - labelHeight - 4);
                int colWidth = Math.max(12, getWidth() / count);
                int barWidth = Math.min(12, Math.max(6, colWidth - 6));
                g.setFont(UiTokens.numberFont(10, Font.PLAIN));
                for (int i = 0; i < count; i++) {
                    long val = i < values.size() ? values.get(i) : 0L;
                    int xCenter = i * colWidth + colWidth / 2;
                    int barX = xCenter - barWidth / 2;
                    boolean isCurrent = i == currentIndex;
                    int height = val == 0 ? 3
                            : Math.max(4, (int) Math.round(barAreaHeight * (double) val / max));
                    int barY = barAreaHeight - height + 2;
                    if (val == 0) {
                        g.setColor(new Color(0xECECF0));
                    } else if (isCurrent) {
                        g.setColor(UiTokens.BRAND);
                    } else {
                        g.setColor(new Color(0xD8D8DF));
                    }
                    g.fillRoundRect(barX, barY, barWidth, height, 4, 4);

                    String monthLabel = String.valueOf(i + 1);
                    int textW = g.getFontMetrics().stringWidth(monthLabel);
                    g.setColor(isCurrent ? UiTokens.BRAND : UiTokens.TEXT_TERTIARY);
                    g.drawString(monthLabel, xCenter - textW / 2, getHeight() - 2);
                }
            } finally {
                g.dispose();
            }
        }
    }
}
