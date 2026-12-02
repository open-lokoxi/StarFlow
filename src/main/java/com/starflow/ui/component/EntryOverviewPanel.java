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
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.time.LocalDate;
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
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import com.starflow.application.query.BillView;
import com.starflow.application.statistics.EntryOverviewView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.validation.Money;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/** 记一笔右侧上下文栏：三张堆叠圆角白卡（本月概览、12个月迷你趋势、最近 4 条账单及点击详情浮层）。 */
public final class EntryOverviewPanel extends JPanel {
    private static final DateTimeFormatter TIME_ONLY = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final JLabel monthTitle = new JLabel("本月概览");
    private final JLabel yearMeta = new JLabel("");
    private final JLabel expenseValue = new JLabel("¥0.00");
    private final JLabel incomeValue = new JLabel("¥0.00");
    private final JLabel balanceValue = new JLabel("¥0.00");
    private final MiniTrend trend = new MiniTrend();
    private final JPanel recent = new JPanel();
    private final java.util.Map<UUID, RecentRowRef> recentRows = new java.util.LinkedHashMap<>();
    private UUID expandedBillId;
    private JPopupMenu activeDetailPopup;
    private Runnable viewAllAction = () -> { };
    private Consumer<UUID> viewDetailAction = ignored -> { };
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
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 12), 16, 18);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 180));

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
        JLabel incLabel = new JLabel("本月收入");
        incLabel.setFont(UiTokens.uiFont(11, Font.PLAIN));
        incLabel.setForeground(UiTokens.TEXT_TERTIARY);
        incomeValue.setFont(UiTokens.numberFont(14, Font.BOLD));
        incomeValue.setForeground(UiTokens.INCOME);
        incCol.add(incLabel, BorderLayout.NORTH);
        incCol.add(incomeValue, BorderLayout.CENTER);

        JPanel balCol = new JPanel(new BorderLayout(0, 2));
        balCol.setOpaque(false);
        JLabel balLabel = new JLabel("本月结余");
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
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 12), 16, 18);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 148));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel trendTitle = new JLabel("月度趋势");
        trendTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        trendTitle.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel unit = new JLabel("1–12月");
        unit.setFont(UiTokens.uiFont(11, Font.PLAIN));
        unit.setForeground(UiTokens.TEXT_TERTIARY);
        header.add(trendTitle, BorderLayout.WEST);
        header.add(unit, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        trend.setPreferredSize(new Dimension(256, 84));
        card.add(trend, BorderLayout.CENTER);
        return card;
    }

    private JPanel recentCard() {
        JPanel card = UIComponents.elevatedCard(new BorderLayout(0, 10), 16, 18);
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
        recentRows.clear();
        if (view == null) {
            expandedBillId = null;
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
            UIComponents.RoundedPanel row = createRecentRow(bill);
            recentRows.put(bill.id(), new RecentRowRef(row, bill));
            if (bill.id().equals(expandedBillId)) {
                applyExpandedStyle(row, true);
            }
            recent.add(row);
            recent.add(Box.createVerticalStrut(4));
        }
        if (expandedBillId != null && !recentRows.containsKey(expandedBillId)) {
            expandedBillId = null;
        }
        if (view.recentBills().isEmpty()) {
            addEmptyRecent();
        }
        refreshLayout();
    }

    public UUID expandedBillId() {
        return expandedBillId;
    }

    public void expandBill(UUID billId) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("右栏概览必须在 EDT 更新。");
        }
        expandedBillId = billId;
        for (var entry : recentRows.entrySet()) {
            applyExpandedStyle(entry.getValue().row(), entry.getKey().equals(billId));
        }
        RecentRowRef ref = billId == null ? null : recentRows.get(billId);
        if (ref != null && ref.row().isShowing()) {
            showRecentDetailPopover(ref.row(), ref.bill());
        }
    }

    /** 测试辅助：模拟点击后保持展开锚点样式，不依赖真实窗口弹出。 */
    void applyExpandedForTest(UUID billId) {
        expandedBillId = billId;
        for (var entry : recentRows.entrySet()) {
            applyExpandedStyle(entry.getValue().row(), entry.getKey().equals(billId));
        }
    }

    private record RecentRowRef(UIComponents.RoundedPanel row, BillView bill) {
    }

    private void applyExpandedStyle(UIComponents.RoundedPanel row, boolean active) {
        row.setFillColor(active ? UiTokens.BRAND_SUBTLE : new Color(0, 0, 0, 0));
        row.setBorderColor(active ? UiTokens.BRAND_BORDER : null);
    }

    private void closeRecentDetailPopover(boolean restoreFocus) {
        JPopupMenu popup = activeDetailPopup;
        activeDetailPopup = null;
        if (popup != null) {
            popup.setVisible(false);
        }
        UUID previous = expandedBillId;
        expandedBillId = null;
        for (RecentRowRef ref : recentRows.values()) {
            applyExpandedStyle(ref.row(), false);
        }
        if (restoreFocus && previous != null) {
            RecentRowRef ref = recentRows.get(previous);
            if (ref != null) {
                ref.row().requestFocusInWindow();
            }
        }
    }

    private void addEmptyRecent() {
        JLabel empty = new JLabel("还没有最近账单", SwingConstants.CENTER);
        empty.setFont(UiTokens.uiFont(12, Font.PLAIN));
        empty.setForeground(UiTokens.TEXT_TERTIARY);
        empty.setBorder(BorderFactory.createEmptyBorder(20, 0, 20, 0));
        empty.setAlignmentX(Component.LEFT_ALIGNMENT);
        recent.add(empty);
    }

    private UIComponents.RoundedPanel createRecentRow(BillView bill) {
        UIComponents.RoundedPanel row = new UIComponents.RoundedPanel(
                new BorderLayout(10, 0), 11, new Color(0, 0, 0, 0), null, false);
        row.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        // 左侧分类语义图标徽章（对齐 Web 原型 .cat-card-icon）
        JLabel badge = new JLabel(IconLoader.categoryBadgeIcon(
                bill.categoryIconKey(), bill.categoryColorHex(), 32));

        // 中间用途 + 日期时间/分类
        JPanel info = new JPanel(new BorderLayout(0, 2));
        info.setOpaque(false);
        JLabel purpose = new JLabel(bill.merchantOrPurpose());
        purpose.setFont(UiTokens.uiFont(13, Font.BOLD));
        purpose.setForeground(UiTokens.TEXT_PRIMARY);
        JLabel meta = new JLabel(formatRelativeDateTime(bill) + " · " + bill.categoryName());
        meta.setFont(UiTokens.uiFont(11, Font.PLAIN));
        meta.setForeground(UiTokens.TEXT_TERTIARY);
        info.add(purpose, BorderLayout.NORTH);
        info.add(meta, BorderLayout.SOUTH);

        // 右侧金额
        JLabel amount = new JLabel((bill.type() == BillType.INCOME ? "+" : "-")
                + "¥" + Money.formatCent(bill.amountCent()));
        amount.setFont(UiTokens.numberFont(13, Font.BOLD));
        amount.setForeground(bill.type() == BillType.INCOME ? UiTokens.INCOME : UiTokens.EXPENSE);

        row.add(badge, BorderLayout.WEST);
        row.add(info, BorderLayout.CENTER);
        row.add(amount, BorderLayout.EAST);

        java.awt.event.MouseAdapter interaction = new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent event) {
                row.setFillColor(new Color(0xF5F6F9));
                row.setBorderColor(UiTokens.BORDER);
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent event) {
                boolean active = bill.id().equals(expandedBillId);
                row.setFillColor(active ? UiTokens.BRAND_SUBTLE : new Color(0, 0, 0, 0));
                row.setBorderColor(active ? UiTokens.BRAND_BORDER : null);
            }

            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (activeDetailPopup != null && activeDetailPopup.isVisible()
                        && bill.id().equals(expandedBillId)) {
                    closeRecentDetailPopover(true);
                } else {
                    showRecentDetailPopover(row, bill);
                }
            }
        };
        row.addMouseListener(interaction);
        info.addMouseListener(interaction);
        badge.addMouseListener(interaction);
        amount.addMouseListener(interaction);
        return row;
    }

    private void showRecentDetailPopover(UIComponents.RoundedPanel anchorRow, BillView bill) {
        closeRecentDetailPopover(false);
        expandedBillId = bill.id();
        JPopupMenu popup = new JPopupMenu();
        popup.setOpaque(false);
        popup.setBorder(BorderFactory.createEmptyBorder(3, 3, 6, 3));

        JPanel card = UIComponents.roundedBox(new BorderLayout(0, 10), 16,
                UiTokens.ELEVATED_BG, UiTokens.BRAND_BORDER, false, new Insets(14, 16, 14, 16));
        card.setPreferredSize(new Dimension(Math.max(268, anchorRow.getWidth()), 224));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BRAND_BORDER),
                BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        card.putClientProperty("FlatLaf.style", "arc: 16; background: #FFFFFF; borderColor: #B8D8FF");

        // 顶部标题与金额
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(0, 0, 10, 0)));
        JPanel titleCol = new JPanel(new BorderLayout(0, 2));
        titleCol.setOpaque(false);
        JLabel title = new JLabel(bill.merchantOrPurpose());
        title.setFont(UiTokens.uiFont(14, Font.BOLD));
        title.setForeground(UiTokens.TEXT_PRIMARY);
        String subText = FULL_DATE.format(bill.occurredAt().toLocalDate())
                + (bill.timePrecision() == TimePrecision.SECOND
                ? " " + TIME_ONLY.format(bill.occurredAt().toLocalTime()) : " · 未记录时间")
                + " · " + bill.categoryName();
        JLabel sub = new JLabel(subText);
        sub.setFont(UiTokens.uiFont(11, Font.PLAIN));
        sub.setForeground(UiTokens.TEXT_SECONDARY);
        titleCol.add(title, BorderLayout.NORTH);
        titleCol.add(sub, BorderLayout.SOUTH);

        JLabel amount = new JLabel((bill.type() == BillType.INCOME ? "+" : "-")
                + "¥" + Money.formatCent(bill.amountCent()));
        amount.setFont(UiTokens.numberFont(16, Font.BOLD));
        amount.setForeground(bill.type() == BillType.INCOME ? UiTokens.INCOME : UiTokens.EXPENSE);
        top.add(titleCol, BorderLayout.CENTER);
        top.add(amount, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);

        // 中部详情（标签、支付方式、备注）
        JPanel details = new JPanel(new GridBagLayout());
        details.setOpaque(false);
        addDetailRow(details, 0, "标签",
                bill.tagNames().isEmpty() ? "无" : String.join("、", bill.tagNames()));
        addDetailRow(details, 1, "支付", paymentLabel(bill.paymentMethod()));
        addDetailRow(details, 2, "备注",
                bill.note() == null || bill.note().isBlank() ? "无" : bill.note());
        card.add(details, BorderLayout.CENTER);

        // 底部操作按钮（查看详情 / 编辑账单，只读不提供删除）
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        JButton detailBtn = UIComponents.secondaryButton("查看详情");
        detailBtn.setFont(UiTokens.uiFont(12, Font.PLAIN));
        detailBtn.setMargin(new Insets(5, 12, 5, 12));
        detailBtn.addActionListener(event -> {
            popup.setVisible(false);
            viewDetailAction.accept(bill.id());
        });
        JButton editBtn = UIComponents.primaryButton("编辑账单");
        editBtn.setFont(UiTokens.uiFont(12, Font.BOLD));
        editBtn.setMargin(new Insets(5, 12, 5, 12));
        editBtn.addActionListener(event -> {
            popup.setVisible(false);
            editAction.accept(bill.id());
        });
        actions.add(detailBtn);
        actions.add(editBtn);
        card.add(actions, BorderLayout.SOUTH);


        popup.add(card);
        applyExpandedStyle(anchorRow, true);
        popup.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) { }
            @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
                if (activeDetailPopup == popup) {
                    activeDetailPopup = null;
                    expandedBillId = null;
                    applyExpandedStyle(anchorRow, false);
                }
            }
            @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
                if (activeDetailPopup == popup) {
                    activeDetailPopup = null;
                    expandedBillId = null;
                    applyExpandedStyle(anchorRow, false);
                }
            }
        });
        activeDetailPopup = popup;
        popup.show(anchorRow, 0, anchorRow.getHeight() + 6);
    }

    private static void addDetailRow(JPanel grid, int y, String label, String value) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = y;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.insets = new Insets(3, 0, 3, 10);
        gbc.gridx = 0;
        gbc.weightx = 0;
        JLabel dt = new JLabel(label);
        dt.setFont(UiTokens.uiFont(12, Font.PLAIN));
        dt.setForeground(UiTokens.TEXT_TERTIARY);
        grid.add(dt, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(3, 0, 3, 0);
        JLabel dd = new JLabel(value);
        dd.setFont(UiTokens.uiFont(12, Font.PLAIN));
        dd.setForeground(UiTokens.TEXT_PRIMARY);
        grid.add(dd, gbc);
    }

    private static String formatRelativeDateTime(BillView bill) {
        LocalDate date = bill.occurredAt().toLocalDate();
        LocalDate today = LocalDate.now();
        String dayPart = date.equals(today) ? "今天"
                : date.equals(today.minusDays(1)) ? "昨天" : MONTH_DAY.format(date);
        String timePart = bill.timePrecision() == TimePrecision.SECOND
                ? TIME_ONLY.format(bill.occurredAt().toLocalTime()) : "未记录时间";
        return dayPart + " " + timePart;
    }

    private static String paymentLabel(PaymentMethod method) {
        if (method == null) {
            return "未指定";
        }
        return switch (method) {
            case WECHAT -> "微信";
            case ALIPAY -> "支付宝";
            case BANK_CARD -> "银行卡";
            case CASH -> "现金";
            case OTHER -> "其他";
        };
    }

    private static Color parseHexColor(String hex, Color fallback) {
        if (hex == null || !hex.startsWith("#") || hex.length() != 7) {
            return fallback;
        }
        try {
            return Color.decode(hex);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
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

    public void setViewDetailAction(Consumer<UUID> action) {
        viewDetailAction = Objects.requireNonNull(action);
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
                int labelHeight = 18;
                int topPad = 6;
                int barAreaHeight = Math.max(16, getHeight() - labelHeight - topPad - 4);
                double colWidth = (double) getWidth() / count;
                int barWidth = (int) Math.min(13, Math.max(7, colWidth - 6));
                g.setFont(UiTokens.numberFont(10, Font.PLAIN));
                for (int i = 0; i < count; i++) {
                    long val = i < values.size() ? values.get(i) : 0L;
                    int xCenter = (int) Math.round(i * colWidth + colWidth / 2.0);
                    int barX = xCenter - barWidth / 2;
                    boolean isCurrent = i == currentIndex;
                    int height = val == 0 ? 3
                            : Math.max(6, (int) Math.round(barAreaHeight * (double) val / max));
                    int barY = topPad + barAreaHeight - height;
                    if (val == 0) {
                        g.setColor(new Color(0xECECF0));
                    } else if (isCurrent) {
                        g.setColor(UiTokens.BRAND);
                    } else {
                        g.setColor(new Color(0xD8D8DF));
                    }
                    g.fillRoundRect(barX, barY, barWidth, height, 5, 5);

                    String monthLabel = String.valueOf(i + 1);
                    int textW = g.getFontMetrics().stringWidth(monthLabel);
                    g.setFont(UiTokens.numberFont(10, isCurrent ? Font.BOLD : Font.PLAIN));
                    g.setColor(isCurrent ? UiTokens.BRAND : UiTokens.TEXT_TERTIARY);
                    g.drawString(monthLabel, xCenter - textW / 2, getHeight() - 2);
                }
            } finally {
                g.dispose();
            }
        }
    }
}
