package com.starflow.ui.component.statistics;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.validation.Money;
import com.starflow.ui.theme.UiTokens;

/** 全年每日热力点阵纯 Swing 自绘组件：月份与星期刻度、子范围蓝色框、收/支/总图例与悬停提示。 */
public final class AnnualHeatmapPanel extends JPanel {
    private static final Color EMPTY = new Color(0xEFEFF4);
    private static final Color OUT_OF_RANGE = new Color(0xF6F6F9);
    private static final Color BALANCED = new Color(0x0071E3);
    private static final Color SUBRANGE_BORDER = new Color(0x9BC8FF);
    private static final Color[] GREEN = {
            new Color(0xCBEBD9), new Color(0x8ED4AE),
            new Color(0x4FB57F), new Color(0x248A5B)
    };
    private static final Color[] RED = {
            new Color(0xFAD9D6), new Color(0xF0ACA5),
            new Color(0xE27E74), new Color(0xD15B52)
    };
    private static final int LEFT = 24;
    private static final int RIGHT = 10;
    private static final int TOP = 24;
    private static final int BOTTOM = 30;
    private static final int GAP = 3;

    private final AnnualHeatmapListener listener;
    private StatisticsView view;
    private SelectionState selection = SelectionState.none();
    private LocalDate today = LocalDate.now();
    private final List<Cell> cells = new ArrayList<>();
    private LocalDate hoveredDate;

    public AnnualHeatmapPanel(AnnualHeatmapListener listener) {
        this.listener = listener;
        setOpaque(false);
        setMinimumSize(new Dimension(320, 190));
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                Cell hit = hitTest(event.getPoint());
                if (hit != null && !hit.future() && hit.enabled()) {
                    listener.onDayClicked(hit.day().date());
                }
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                Cell hit = hitTest(event.getPoint());
                LocalDate next = hit == null ? null : hit.day().date();
                if (!java.util.Objects.equals(hoveredDate, next)) {
                    hoveredDate = next;
                    if (hit != null) {
                        setCursor(hit.enabled() && !hit.future()
                                ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                                : Cursor.getDefaultCursor());
                        setToolTipText(tooltipFor(hit));
                    } else {
                        setCursor(Cursor.getDefaultCursor());
                        setToolTipText(null);
                    }
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent event) {
                if (hoveredDate != null) {
                    hoveredDate = null;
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

    private Cell hitTest(Point point) {
        for (Cell cell : cells) {
            if (cell.bounds().contains(point)) {
                return cell;
            }
        }
        return null;
    }

    private String tooltipFor(Cell cell) {
        DailyTotal d = cell.day();
        long net = d.incomeCent() - d.expenseCent();
        String status = cell.future() ? "（未来日期不可选）"
                : !cell.enabled() ? "（外层时间范围外）" : "";
        return "<html><b>" + d.date() + "</b> " + status
                + "<br>收入：<span style='color:#248A5B'>¥" + Money.formatCent(d.incomeCent()) + "</span>"
                + "<br>支出：<span style='color:#D15B52'>¥" + Money.formatCent(d.expenseCent()) + "</span>"
                + "<br>净额：" + (net >= 0 ? "+" : "-") + "¥" + Money.formatCent(Math.abs(net))
                + "</html>";
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            cells.clear();
            if (view == null || view.calendarDays().isEmpty()) {
                g.setFont(UiTokens.uiFont(13, Font.PLAIN));
                g.setColor(UiTokens.TEXT_TERTIARY);
                g.drawString("暂无全年数据", LEFT, getHeight() / 2);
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
        int availW = Math.max(1, getWidth() - LEFT - RIGHT);
        int availH = Math.max(1, getHeight() - TOP - BOTTOM);
        int gap = availW < 440 ? 2 : GAP;
        int cell = Math.max(4, Math.min(13, Math.min(availW / columns, availH / rows) - gap));
        int step = cell + gap;
        int gridWidth = columns * step - gap;
        int startX = LEFT + Math.max(0, (availW - gridWidth) / 2);
        int startY = TOP + Math.max(0, (availH - (rows * step - gap)) / 2);

        // 左侧星期标签
        g.setFont(UiTokens.uiFont(10, Font.PLAIN));
        g.setColor(UiTokens.TEXT_TERTIARY);
        String[] weekLabels = {"一", "", "三", "", "五", "", "日"};
        for (int r = 0; r < 7; r++) {
            if (!weekLabels[r].isEmpty()) {
                g.drawString(weekLabels[r], Math.max(4, startX - 16), startY + r * step + cell - 1);
            }
        }

        LocalDate yearStart = view.calendarDays().getFirst().date();
        int firstColumnOffset = (yearStart.getDayOfWeek().getValue() + 6) % 7;
        int lastMonthLabeled = -1;
        int lastLabelX = -100;

        for (DailyTotal day : view.calendarDays()) {
            int dayIndex = (int) (day.date().toEpochDay() - yearStart.toEpochDay());
            int slot = dayIndex + firstColumnOffset;
            int column = slot / 7;
            int row = slot % 7;
            int x = startX + column * step;
            int y = startY + row * step;

            // 月份标签
            int month = day.date().getMonthValue();
            if (month != lastMonthLabeled && day.date().getDayOfMonth() <= 7 && x - lastLabelX >= 22) {
                g.setFont(UiTokens.uiFont(10, Font.PLAIN));
                g.setColor(UiTokens.TEXT_TERTIARY);
                g.drawString(month + "月", x, startY - 6);
                lastMonthLabeled = month;
                lastLabelX = x;
            }

            Rectangle bounds = new Rectangle(x, y, cell, cell);
            boolean future = day.date().isAfter(today);
            boolean enabled = view.effectiveOuterRange().contains(day.date()) && !future;
            boolean inSubRange = enabled && view.activeListRange() != null
                    && view.activeListRange().contains(day.date());

            g.setColor(colorFor(day, future, enabled));
            g.fillRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, 3, 3);

            if (inSubRange) {
                g.setColor(SUBRANGE_BORDER);
                g.setStroke(new BasicStroke(1f));
                g.drawRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, 3, 3);
            }

            if (selection instanceof SelectionState.Day selected && selected.date().equals(day.date())) {
                g.setColor(UiTokens.BRAND);
                g.setStroke(new BasicStroke(1.8f));
                g.drawRoundRect(bounds.x - 1, bounds.y - 1, bounds.width + 1, bounds.height + 1, 4, 4);
            } else if (day.date().equals(hoveredDate)) {
                g.setColor(UiTokens.TEXT_PRIMARY);
                g.setStroke(new BasicStroke(1.4f));
                g.drawRoundRect(bounds.x - 1, bounds.y - 1, bounds.width + 1, bounds.height + 1, 4, 4);
            }

            cells.add(new Cell(day, bounds, future, enabled));
        }
    }

    private Color colorFor(DailyTotal day, boolean future, boolean enabled) {
        if (future || !enabled) {
            return OUT_OF_RANGE;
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
        g.setFont(UiTokens.uiFont(11, Font.PLAIN));
        FontMetrics fm = g.getFontMetrics();
        int y = getHeight() - 8;
        CalendarMetric metric = view == null ? CalendarMetric.TOTAL : view.derivedMetric();
        if (metric == CalendarMetric.TOTAL) {
            int totalW = 240;
            int x = Math.max(LEFT, (getWidth() - totalW) / 2);
            x = drawLegendSwatch(g, fm, x, y, EMPTY, "无记录");
            x = drawLegendScale(g, fm, x + 8, y, RED, "净支出");
            x = drawLegendSwatch(g, fm, x + 8, y, BALANCED, "持平");
            drawLegendScale(g, fm, x + 8, y, GREEN, "净收入");
        } else if (metric == CalendarMetric.INCOME) {
            int x = Math.max(LEFT, (getWidth() - 180) / 2);
            x = drawLegendSwatch(g, fm, x, y, EMPTY, "无记录");
            x = drawLegendScale(g, fm, x + 10, y, GREEN, "收入低 → 高");
        } else {
            int x = Math.max(LEFT, (getWidth() - 180) / 2);
            x = drawLegendSwatch(g, fm, x, y, EMPTY, "无记录");
            drawLegendScale(g, fm, x + 10, y, RED, "支出低 → 高");
        }
    }

    private static int drawLegendSwatch(Graphics2D g, FontMetrics fm, int x, int y, Color color, String label) {
        g.setColor(color);
        g.fillRoundRect(x, y - 9, 9, 9, 2, 2);
        g.setColor(UiTokens.TEXT_SECONDARY);
        g.drawString(label, x + 13, y - 1);
        return x + 13 + fm.stringWidth(label);
    }

    private static int drawLegendScale(Graphics2D g, FontMetrics fm, int x, int y, Color[] palette, String label) {
        for (Color c : palette) {
            g.setColor(c);
            g.fillRoundRect(x, y - 9, 8, 9, 2, 2);
            x += 10;
        }
        g.setColor(UiTokens.TEXT_SECONDARY);
        g.drawString(label, x + 3, y - 1);
        return x + 3 + fm.stringWidth(label);
    }

    private record Cell(DailyTotal day, Rectangle bounds, boolean future, boolean enabled) {
    }
}
