package com.starflow.ui.component.statistics;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.starflow.application.statistics.StatisticsContext;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.application.statistics.DefaultStatisticsService;
import com.starflow.application.query.DefaultQueryService;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnualHeatmapPanelTest {
    @Test
    void heatmapBuildsCalendarWithoutClickingThroughBackend() throws Exception {
        LocalDate today = LocalDate.of(2026, 11, 20);
        AppSnapshot snapshot = new AppSnapshot(1, DomainFixtures.appData(DomainFixtures.category(),
                java.util.List.of(DomainFixtures.bill()), java.util.List.of(DomainFixtures.tag()),
                java.util.List.of(), DomainFixtures.settings()), DomainFixtures.CLOCK);
        StatisticsView view = new DefaultStatisticsService(new DefaultQueryService()).calculate(snapshot,
                new StatisticsContext(null, null, today, com.starflow.application.query.BillQuery.none(),
                        new com.starflow.application.statistics.SelectionState.None(),
                        com.starflow.application.query.BillSortKey.OCCURRED_DESC), today);
        AnnualHeatmapPanel panel = new AnnualHeatmapPanel(new AnnualHeatmapListener() {
            @Override public void onDayClicked(LocalDate date) { }
            @Override public void onMetricSelected(com.starflow.domain.enums.CalendarMetric metric) { }
        });
        panel.setSize(720, 400);
        javax.swing.SwingUtilities.invokeAndWait(() ->
                panel.render(view, com.starflow.application.statistics.SelectionState.none(), today));
        assertTrue(view.calendarDays().size() == 365 || view.calendarDays().size() == 366);
    }
}
