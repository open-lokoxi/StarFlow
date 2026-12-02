package com.starflow.ui.component.statistics;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.validation.Money;
import com.starflow.ui.theme.UiTokens;

/** 总览柱状图纯 Swing 自绘组件：宽圆角柱体、Y 轴刻度、柔和选中聚焦与悬停提示。 */
public final class OverviewBarChartPanel extends JPanel {
    private static final Color INCOME = new Color(0x248A5B);
    private static final Color EXPENSE = new Color(0xD15B52);
    private static final Color GRID = new Color(0xECEEF2);
    private static final Color ZERO = new Color(0xE2E4EA);
    private static final int LEFT = 54;
    private static final int RIGHT = 16;
    private static final int TOP = 18;
    private static final int BOTTOM = 38;

    private final OverviewBarChartListener listener;
    private StatisticsView view;
    private SelectionState selection = SelectionState.none();
    private int hoveredIndex = -1;
    private BillType hoveredType;

    public OverviewBarChartPanel(OverviewBarChartListener listener) {
        this.listener = listener;
        setOpaque(false);
        setMinimumSize(new Dimension(320, 190));
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                handleClick(event.getX(), event.getY());
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                updateHover(event.getX(), event.getY());
            }

            @Override
            public void mouseExited(MouseEvent event) {
                if (hoveredIndex != -1) {
                    hoveredIndex = -1;
                    hoveredType = null;
                    setCursor(Cursor.getDefaultCursor());
                    setToolTipText(null);
                    repaint();
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    public void render(StatisticsView view, SelectionState selection) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("图表 render 必须在 EDT 调用。");
        }
        this.view = view;
        this.selection = selection == null ? SelectionState.none() : selection;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int chartHeight = Math.max(1, getHeight() - TOP - BOTTOM);
            long max = computeMax();
            paintGridAndAxis(g, chartHeight, max);
            if (view == null || view.buckets().isEmpty()) {
                g.setFont(UiTokens.uiFont(13, Font.PLAIN));
                g.setColor(UiTokens.TEXT_TERTIARY);
                String empty = "当前周期还没有账单";
                int tw = g.getFontMetrics().stringWidth(empty);
                g.drawString(empty, LEFT + (getWidth() - LEFT - RIGHT - tw) / 2, TOP + chartHeight / 2);
                return;
            }
            paintBars(g, chartHeight, max);
        } finally {
            g.dispose();
        }
    }

    private long computeMax() {
        if (view == null || view.buckets().isEmpty()) {
            return 0;
        }
        long max = 0;
        for (BucketTotal total : view.buckets()) {
            max = Math.max(max, Math.max(total.incomeCent(), total.expenseCent()));
        }
        return max;
    }

    private void paintGridAndAxis(Graphics2D g, int chartHeight, long max) {
        g.setFont(UiTokens.numberFont(11, Font.PLAIN));
        FontMetrics fm = g.getFontMetrics();
        int lines = 2;
        for (int line = 0; line <= lines; line++) {
            int y = TOP + chartHeight * line / lines;
            g.setColor(GRID);
            g.drawLine(LEFT, y, getWidth() - RIGHT, y);

            long tickVal = max <= 0 ? 0 : Math.round(max * (double) (lines - line) / lines);
            String label = "¥" + formatShortYuan(tickVal);
            g.setColor(UiTokens.TEXT_TERTIARY);
            g.drawString(label, LEFT - fm.stringWidth(label) - 8, y + 4);
        }
    }

    private void paintBars(Graphics2D g, int chartHeight, long max) {
        int count = view.buckets().size();
        int chartWidth = Math.max(1, getWidth() - LEFT - RIGHT);
        double slot = (double) chartWidth / count;
        int barGap = 4;
        int barWidth = (int) Math.max(10, Math.min(20, (slot - 16 - barGap) / 2.0));
        long safeMax = Math.max(1, max);
        boolean hasBarSelection = selection instanceof SelectionState.Bar;
        CalendarMetric metric = view.derivedMetric();

        for (int index = 0; index < count; index++) {
            BucketTotal total = view.buckets().get(index);
            int center = (int) Math.round(LEFT + slot * index + slot / 2.0);
            int incX = center - barWidth - barGap / 2;
            int expX = center + barGap / 2;

            boolean bucketSelected = selection instanceof SelectionState.Bar bar
                    && bar.bucketKey().equals(total.bucket().key());
            boolean dayInBucket = selection instanceof SelectionState.Day day
                    && total.bucket().range().contains(day.date());
            boolean incomeSelected = bucketSelected
                    && (metric == CalendarMetric.INCOME || metric == CalendarMetric.TOTAL);
            boolean expenseSelected = bucketSelected
                    && (metric == CalendarMetric.EXPENSE || metric == CalendarMetric.TOTAL);

            float incAlpha = hasBarSelection ? (incomeSelected ? 1.0f : 0.25f) : 1.0f;
            float expAlpha = hasBarSelection ? (expenseSelected ? 1.0f : 0.25f) : 1.0f;

            boolean incHovered = hoveredIndex == index && hoveredType == BillType.INCOME;
            boolean expHovered = hoveredIndex == index && hoveredType == BillType.EXPENSE;

            paintBar(g, incX, barWidth, chartHeight, total.incomeCent(), safeMax, INCOME,
                    incAlpha, incomeSelected, incHovered);
            paintBar(g, expX, barWidth, chartHeight, total.expenseCent(), safeMax, EXPENSE,
                    expAlpha, expenseSelected, expHovered);

            String label = total.bucket().label();
            boolean highlightLabel = bucketSelected || dayInBucket || hoveredIndex == index;
            g.setFont(UiTokens.numberFont(11, highlightLabel ? Font.BOLD : Font.PLAIN));
            FontMetrics metrics = g.getFontMetrics();
            int textX = center - metrics.stringWidth(label) / 2;
            g.setColor(bucketSelected || dayInBucket ? UiTokens.BRAND : UiTokens.TEXT_TERTIARY);
            g.drawString(label, Math.max(LEFT, textX), TOP + chartHeight + 18);

            if (bucketSelected || dayInBucket) {
                g.setColor(UiTokens.BRAND);
                g.fillOval(center - 2, TOP + chartHeight + 23, 5, 5);
            }
        }
    }

    private void paintBar(Graphics2D g, int x, int width, int chartHeight, long value, long max,
                          Color color, float alpha, boolean selected, boolean hovered) {
        int baseY = TOP + chartHeight;
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (alpha < 1.0f) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            }
            if (value <= 0) {
                g2.setColor(ZERO);
                g2.fillRoundRect(x, baseY - 3, width, 3, 2, 2);
                return;
            }
            int barHeight = Math.max(6, (int) Math.round((chartHeight - 4) * (double) value / max));
            int y = baseY - barHeight;
            g2.setColor(hovered ? color.brighter() : color);
            g2.fillRoundRect(x, y, width, barHeight, 6, 6);
            if (selected) {
                g2.setColor(UiTokens.BRAND);
                g2.setStroke(new BasicStroke(1.8f));
                g2.drawRoundRect(x - 1, y - 1, width + 1, barHeight + 1, 7, 7);
            }
        } finally {
            g2.dispose();
        }
    }

    private void updateHover(int x, int y) {
        if (view == null || view.buckets().isEmpty()) {
            return;
        }
        int chartWidth = Math.max(1, getWidth() - LEFT - RIGHT);
        int chartHeight = Math.max(1, getHeight() - TOP - BOTTOM);
        if (x < LEFT || x >= getWidth() - RIGHT || y < TOP || y > TOP + chartHeight) {
            if (hoveredIndex != -1) {
                hoveredIndex = -1;
                hoveredType = null;
                setCursor(Cursor.getDefaultCursor());
                setToolTipText(null);
                repaint();
            }
            return;
        }
        double slot = (double) chartWidth / view.buckets().size();
        int index = Math.min(view.buckets().size() - 1, (int) ((x - LEFT) / Math.max(1.0, slot)));
        int center = (int) Math.round(LEFT + slot * index + slot / 2.0);
        BillType type = x < center ? BillType.INCOME : BillType.EXPENSE;
        if (hoveredIndex != index || hoveredType != type) {
            hoveredIndex = index;
            hoveredType = type;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            BucketTotal total = view.buckets().get(index);
            long net = total.incomeCent() - total.expenseCent();
            setToolTipText("<html><b>" + total.bucket().label() + "</b>"
                    + "<br>收入：<span style='color:#248A5B'>¥" + Money.formatCent(total.incomeCent()) + "</span>"
                    + "<br>支出：<span style='color:#D15B52'>¥" + Money.formatCent(total.expenseCent()) + "</span>"
                    + "<br>结余：¥" + Money.formatCent(net)
                    + "<br><span style='color:#86868B'>点击可筛选该区间（"
                    + (type == BillType.INCOME ? "收入" : "支出") + "）</span></html>");
            repaint();
        }
    }

    private void handleClick(int x, int y) {
        if (view == null || view.buckets().isEmpty()) {
            return;
        }
        int chartWidth = Math.max(1, getWidth() - LEFT - RIGHT);
        int chartHeight = Math.max(1, getHeight() - TOP - BOTTOM);
        if (x < LEFT || x >= getWidth() - RIGHT || y < TOP || y > TOP + chartHeight) {
            return;
        }
        double slot = (double) chartWidth / view.buckets().size();
        int index = Math.min(view.buckets().size() - 1, (int) ((x - LEFT) / Math.max(1.0, slot)));
        int center = (int) Math.round(LEFT + slot * index + slot / 2.0);
        BucketTotal total = view.buckets().get(index);
        listener.onBarClicked(total.bucket(), x < center ? BillType.INCOME : BillType.EXPENSE);
    }

    private static String formatShortYuan(long cent) {
        long yuan = Math.round(cent / 100.0);
        return String.format("%,d", yuan);
    }
}
