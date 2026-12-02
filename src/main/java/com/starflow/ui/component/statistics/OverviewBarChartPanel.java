package com.starflow.ui.component.statistics;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.statistics.BucketTotal;

/** 总览柱状图纯 Swing 自绘组件。 */
public final class OverviewBarChartPanel extends JPanel {
    private static final Color INCOME = new Color(0x248A5B);
    private static final Color EXPENSE = new Color(0xD15B52);
    private static final Color GRID = new Color(0xEAECEF);
    private static final Color ZERO = new Color(0xB9BDC6);
    private static final int LEFT = 44;
    private static final int RIGHT = 16;
    private static final int TOP = 24;
    private static final int BOTTOM = 48;
    private final OverviewBarChartListener listener;
    private StatisticsView view;
    private SelectionState selection = SelectionState.none();

    public OverviewBarChartPanel(OverviewBarChartListener listener) {
        this.listener = listener;
        setOpaque(true);
        setBackground(Color.WHITE);
        setMinimumSize(new Dimension(360, 300));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                handleClick(event.getX(), event.getY());
            }
        });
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
            g.setColor(GRID);
            for (int line = 0; line <= 3; line++) {
                int y = TOP + (getHeight() - TOP - BOTTOM) * line / 3;
                g.drawLine(LEFT, y, getWidth() - RIGHT, y);
            }
            if (view == null || view.buckets().isEmpty()) {
                g.setColor(new Color(0x86868B));
                g.drawString("当前周期还没有账单", LEFT, getHeight() / 2);
                return;
            }
            paintBars(g);
        } finally {
            g.dispose();
        }
    }

    private void paintBars(Graphics2D g) {
        int chartWidth = Math.max(1, getWidth() - LEFT - RIGHT);
        int chartHeight = Math.max(1, getHeight() - TOP - BOTTOM);
        long max = 1;
        for (BucketTotal total : view.buckets()) {
            max = Math.max(max, Math.max(total.incomeCent(), total.expenseCent()));
        }
        int slot = chartWidth / view.buckets().size();
        int barWidth = Math.max(3, Math.min(14, slot / 3));
        FontMetrics metrics = g.getFontMetrics();
        for (int index = 0; index < view.buckets().size(); index++) {
            BucketTotal total = view.buckets().get(index);
            int center = LEFT + slot * index + slot / 2;
            paintBar(g, center - barWidth - 1, chartHeight, total.incomeCent(), max, INCOME);
            paintBar(g, center + 1, chartHeight, total.expenseCent(), max, EXPENSE);
            String label = total.bucket().label();
            int textX = center - metrics.stringWidth(label) / 2;
            g.setColor(new Color(0x86868B));
            g.drawString(label, Math.max(LEFT, textX), getHeight() - 16);
            if (selection instanceof SelectionState.Bar bar && bar.bucketKey().equals(total.bucket().key())) {
                g.setColor(new Color(0x0071E3));
                g.drawRoundRect(LEFT + slot * index + 2, TOP, Math.max(1, slot - 4), chartHeight, 6, 6);
            }
        }
    }

    private void paintBar(Graphics2D g, int x, int height, long value, long max, Color color) {
        int baseY = TOP + height;
        if (value <= 0) {
            g.setColor(ZERO);
            g.fillRoundRect(x, baseY - 3, 4, 3, 2, 2);
            return;
        }
        int barHeight = Math.max(3, (int) Math.round(height * (double) value / max));
        g.setColor(color);
        g.fillRoundRect(x, baseY - barHeight, 4, barHeight, 3, 3);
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
        int slot = chartWidth / view.buckets().size();
        int index = Math.min(view.buckets().size() - 1, (x - LEFT) / Math.max(1, slot));
        int center = LEFT + slot * index + slot / 2;
        BucketTotal total = view.buckets().get(index);
        // 左半柱为收入、右半柱为支出；命中顺序按视觉布局分开。
        listener.onBarClicked(total.bucket(), x < center ? BillType.INCOME : BillType.EXPENSE);
    }
}
