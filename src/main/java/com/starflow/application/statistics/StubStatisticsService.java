package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.List;

import com.starflow.application.query.BillSortKey;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.AmountSummary;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.PeriodWindow;

/** G1 编译与装配占位；G2 由正式统计实现替换。 */
public final class StubStatisticsService implements StatisticsService {
    @Override
    public StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context, LocalDate today) {
        DateRange range = context.outerRange() == null
                ? new DateRange(today, today.plusDays(1)) : context.outerRange();
        ChartGranularity granularity = ChartGranularity.autoForSpanDays(Math.max(1, range.dayCount()));
        PeriodWindow window = new PeriodWindow(granularity, range, range, "", "", false, false, List.of());
        return new StatisticsView(snapshot.revision(), range, false, range.dayCount(), granularity,
                granularity, true, granularity == ChartGranularity.DAY,
                context.anchorDate(), context.anchorDate().getYear(), CalendarMetric.TOTAL,
                window, AmountSummary.of(0, 0), AmountSummary.of(0, 0), List.of(), range,
                List.of(), 0, 0, 0, range, List.of(), List.of(), false, null, 0, false, false);
    }

    @Override
    public EntryOverviewView calculateEntryOverview(AppSnapshot snapshot, LocalDate today, int recentLimit) {
        return new EntryOverviewView(snapshot.revision(), today.getYear(), today.getMonthValue(),
                AmountSummary.of(0, 0), List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L),
                List.of());
    }
}
