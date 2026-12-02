package com.starflow.application.statistics;

import java.util.List;

import com.starflow.application.query.BillView;
import com.starflow.application.query.DateGroupView;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.statistics.AmountSummary;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.DayHighlight;
import com.starflow.domain.statistics.PeriodWindow;

public record StatisticsView(
        long snapshotRevision,
        DateRange effectiveOuterRange,
        boolean customOuterRange,
        long spanDays,
        ChartGranularity autoGranularity,
        ChartGranularity effectiveGranularity,
        boolean autoGranularityActive,
        boolean singleDayForced,
        java.time.LocalDate clampedAnchorDate,
        int anchorYear,
        CalendarMetric derivedMetric,
        PeriodWindow periodWindow,
        AmountSummary outerSummary,
        AmountSummary subRangeSummary,
        List<BucketTotal> buckets,
        DateRange calendarRange,
        List<DailyTotal> calendarDays,
        long calendarMaxMetricCent,
        long maxDailyNetIncomeCent,
        long maxDailyNetExpenseCent,
        DateRange activeListRange,
        List<BillView> list,
        List<DateGroupView> dateGroups,
        boolean flatMode,
        DayHighlight dayHighlight,
        int rawPeriodCount,
        boolean hasPublicFilter,
        boolean hasAnyActiveFilter) {
    public StatisticsView {
        buckets = List.copyOf(buckets);
        calendarDays = List.copyOf(calendarDays);
        list = List.copyOf(list);
        dateGroups = List.copyOf(dateGroups);
    }
}
