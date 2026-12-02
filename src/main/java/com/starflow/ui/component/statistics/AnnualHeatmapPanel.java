package com.starflow.ui.component.statistics;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.DailyTotal;

/** 全年每日热力点阵纯 Swing 自绘组件。 */
public final class AnnualHeatmapPanel extends JPanel {
    private static final Color EMPTY = new Color(0xEAECEF);
    private static final Color FUTURE = new Color(0xF4F4F6);
    private static final Color BALANCED = new Color(0x7F8EA8);
    private static final Color[] GREEN = {
            new Color(0xCBEBD9), new Color(0x8ED4AE),
            new Color(0x4FB57F), new Color(0x248A5B)
    };
    private static final Color[] RED = {
            new Color(0xFAD9D6), new Color(0xF0ACA5),
            new Color(0xE27E74), new Color(0xD15B52)
    };
    private static final int MARGIN = 14;
    private static final int GAP = 3;
    private final AnnualHeatmapListener listener;
    private StatisticsView view;
    private SelectionState selection = SelectionState.none();
    private LocalDate today = LocalDate.now();
    private final List<Cell> cells = new ArrayList<>();

    public AnnualHeatmapPanel(AnnualHeatmapListener listener) {
        this.listener = listener;
        setOpaque(true);
        setBackground(Color.WHITE);
        setMinimumSize(new Dimension(360, 300));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                for (Cell cell : cells) {
                    if (cell.bounds().contains(event.getPoint()) && cell.date() != null
                            && !cell.future() && cell.enabled()) {
                        listener.onDayClicked(cell.date());
                        return;
                    }
                }
            }
        });
    }

    public void render(StatisticsView view, SelectionState selection) {
        render(view, selection, LocalDate.now());
    }

    public void render(StatisticsView view, SelectionState selection, LocalDate today) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("图表 render 必须在 EDT 调用。");
        }
        this.view = view;
        this.selection = selection == null ? SelectionState.none() : selection;
        this.today = today;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            cells.clear();
            if (view == null || view.calendarDays().isEmpty()) {
                g.setColor(new Color(0x86868B));
                g.drawString("暂无全年数据", MARGIN, 32);
                return;
            }
            paintDays(g);
            paintLegend(g);
        } finally {
            g.dispose();
        }
    }

    private void paintDays(Graphics2D g) {
        int columns = 53;
        int rows = 7;
        int availableWidth = Math.max(1, getWidth() - MARGIN * 2 - 50);
        int availableHeight = Math.max(1, getHeight() - MARGIN * 2 - 32);
        int cell = Math.max(4, Math.min(14, Math.min(availableWidth / columns, availableHeight / rows) - GAP));
        int step = cell + GAP;
        LocalDate yearStart = view.calendarDays().getFirst().date();
        int firstColumnOffset = (yearStart.getDayOfWeek().getValue() + 6) % 7;
        for (DailyTotal day : view.calendarDays()) {
            int dayIndex = (int) (day.date().toEpochDay() - yearStart.toEpochDay());
            int slot = dayIndex + firstColumnOffset;
            int column = slot / 7;
            int row = slot % 7;
            java.awt.Rectangle bounds = new java.awt.Rectangle(
                    MARGIN + column * step, MARGIN + row * step, cell, cell);
            boolean future = day.date().isAfter(today);
            boolean enabled = view.effectiveOuterRange().contains(day.date()) && !future;
            g.setColor(colorFor(day, future, enabled));
            g.fillRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, 3, 3);
            if (selection instanceof SelectionState.Day selected && selected.date().equals(day.date())) {
                g.setColor(new Color(0x0071E3));
                g.drawRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, 3, 3);
            }
            cells.add(new Cell(day.date(), bounds, future, enabled));
        }
    }

    private Color colorFor(DailyTotal day, boolean future, boolean enabled) {
        if (future || !enabled) {
            return FUTURE;
        }
        if (day.incomeCent() == 0 && day.expenseCent() == 0) {
            return EMPTY;
        }
        CalendarMetric metric = view.derivedMetric();
        if (metric == CalendarMetric.INCOME) {
            return level(day.incomeCent(), view.calendarMaxMetricCent(), GREEN);
        }
        if (metric == CalendarMetric.EXPENSE) {
            return level(day.expenseCent(), view.calendarMaxMetricCent(), RED);
        }
        long net = day.incomeCent() - day.expenseCent();
        if (net > 0) {
            return level(net, view.maxDailyNetIncomeCent(), GREEN);
        }
        if (net < 0) {
            return level(-net, view.maxDailyNetExpenseCent(), RED);
        }
        return BALANCED;
    }

    private static Color level(long value, long max, Color[] palette) {
        if (value <= 0 || max <= 0) {
            return EMPTY;
        }
        int level = Math.min(3, Math.max(0, (int) Math.ceil(value * 4.0 / max) - 1));
        return palette[level];
    }

    private void paintLegend(Graphics2D g) {
        int y = getHeight() - 12;
        int x = MARGIN;
        String[] labels = {"净支出", "持平", "净收入"};
        Color[] colors = {RED[3], BALANCED, GREEN[3]};
        for (int index = 0; index < labels.length; index++) {
            g.setColor(colors[index]);
            g.fillRoundRect(x, y - 8, 8, 8, 2, 2);
            g.setColor(new Color(0x6E6E73));
            g.drawString(labels[index], x + 12, y);
            x += 64;
        }
    }

    private record Cell(LocalDate date, java.awt.Rectangle bounds, boolean future, boolean enabled) {
    }
}
