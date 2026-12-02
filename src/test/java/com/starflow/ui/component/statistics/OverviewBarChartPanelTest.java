package com.starflow.ui.component.statistics;

import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.PeriodBucket;
import com.starflow.domain.statistics.PeriodWindow;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OverviewBarChartPanelTest {
    @Test
    void clickReturnsExplicitBucketAndBarType() throws Exception {
        AtomicReference<String> clicked = new AtomicReference<>();
        List<Object> values = new ArrayList<>();
        OverviewBarChartPanel chart = new OverviewBarChartPanel(new OverviewBarChartListener() {
            @Override public void onBarClicked(PeriodBucket bucket, BillType barType) {
                clicked.set(bucket.key() + ":" + barType);
            }
            @Override public void onGranularitySelected(com.starflow.domain.enums.ViewMode mode) { }
            @Override public void onAutoGranularityRequested() { }
            @Override public void onStepPeriod(int delta) { }
            @Override public void onClearSelectionRequested() { }
        });
        chart.setSize(720, 320);
        DateRange raw = new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3));
        PeriodBucket bucket = new PeriodBucket("2026-11-01", raw, "11/1");
        PeriodWindow window = new PeriodWindow(ChartGranularity.DAY, raw, raw, "11/1", "2026-11-01",
                false, false, List.of(bucket));
        StatisticsView view = new StatisticsView(1, raw, false, 2, ChartGranularity.DAY,
                ChartGranularity.DAY, true, false, raw.startInclusive(), 2026, CalendarMetric.TOTAL,
                window, new com.starflow.domain.statistics.AmountSummary(0, 0, 0),
                new com.starflow.domain.statistics.AmountSummary(0, 0, 0),
                List.of(new BucketTotal(bucket, 0, 0)), raw, List.of(), 0, 0, 0, raw,
                List.of(), List.of(), false, null, 0, false, false);
        SwingUtilities.invokeAndWait(() -> chart.render(view, SelectionState.none()));

        chart.dispatchEvent(new MouseEvent(chart, MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, 80, 150, 1, false));

        assertEquals("2026-11-01:INCOME", clicked.get());
    }
}
