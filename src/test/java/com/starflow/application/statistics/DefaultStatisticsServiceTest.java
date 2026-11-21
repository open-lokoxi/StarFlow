package com.starflow.application.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.DefaultQueryService;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.DayHighlight;
import com.starflow.support.QueryFixtures;

class DefaultStatisticsServiceTest {

    private static final String ID_A = "44444444-4444-4444-8444-444444444401";
    private static final String ID_B = "44444444-4444-4444-8444-444444444402";
    private static final String ID_C = "44444444-4444-4444-8444-444444444403";
    private static final String ID_D = "44444444-4444-4444-8444-444444444404";

    private final StatisticsService service = new DefaultStatisticsService(new DefaultQueryService());

    @Test
    void yearViewMatchesHandCalculatedMarchTotals() {
        AppSnapshot snapshot = marchSnapshot();

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.YEAR, LocalDate.of(2026, 3, 10), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.none()));

        assertEquals(500000L, view.incomeCent());
        assertEquals(200000L, view.expenseCent());
        assertEquals(300000L, view.balanceCent());
        assertEquals(12, view.buckets().size());
        BucketTotal march = view.buckets().get(2);
        assertEquals("3月", march.bucket().label());
        assertEquals(500000L, march.incomeCent());
        assertEquals(200000L, march.expenseCent());
        assertEquals(0L, view.buckets().get(0).incomeCent());
        assertEquals(0L, view.buckets().get(11).expenseCent());
        assertEquals(365, view.calendarDays().size());
        assertEquals(190000L, view.calendarMaxCent());
        assertEquals(4, view.list().size());
    }

    @Test
    void daySelectionKeepsSummaryAndComputesShareOfMonthBucket() {
        AppSnapshot snapshot = marchSnapshot();

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.YEAR, LocalDate.of(2026, 3, 10), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.day(LocalDate.of(2026, 3, 1))));

        assertEquals(500000L, view.incomeCent());
        assertEquals(200000L, view.expenseCent());
        assertEquals(new DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2)),
                view.selectedRange());
        assertEquals(2, view.list().size());

        DayHighlight highlight = view.highlight().orElseThrow();
        assertEquals(2, highlight.bucketIndex());
        assertEquals(0.2, highlight.income().ratio(), 1e-9);
        assertEquals(0.05, highlight.expense().ratio(), 1e-9);
    }

    @Test
    void weekModeDayShareIsFullForNonZeroBucket() {
        LocalDate day = LocalDate.of(2026, 11, 12);
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 1000L, BillType.EXPENSE, day)));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.WEEK, day, CalendarMetric.EXPENSE, BillQuery.none(),
                        SelectionState.day(day)));

        assertEquals(7, view.buckets().size());
        DayHighlight highlight = view.highlight().orElseThrow();
        assertEquals(3, highlight.bucketIndex());
        assertEquals(1.0, highlight.expense().ratio(), 1e-9);
        assertEquals(0.0, highlight.income().ratio());
        assertEquals(1, view.list().size());
    }

    @Test
    void emptyPeriodReturnsZeroSharesAndNoNan() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of());
        LocalDate day = LocalDate.of(2026, 6, 15);

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.MONTH, day, CalendarMetric.TOTAL, BillQuery.none(),
                        SelectionState.day(day)));

        assertEquals(0L, view.incomeCent());
        assertEquals(0L, view.expenseCent());
        assertEquals(0L, view.balanceCent());
        assertEquals(0L, view.calendarMaxCent());
        assertEquals(365, view.calendarDays().size());
        assertTrue(view.list().isEmpty());

        DayHighlight highlight = view.highlight().orElseThrow();
        assertEquals(0.0, highlight.income().ratio());
        assertEquals(0.0, highlight.expense().ratio());
        assertFalse(Double.isNaN(highlight.income().ratio()));
        assertFalse(Double.isNaN(highlight.expense().ratio()));
    }

    @Test
    void calendarCoversLeapYearIncludingFebruaryTwentyNinth() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 500L, BillType.EXPENSE, LocalDate.of(2024, 2, 29)),
                bill(ID_B, 300L, BillType.INCOME, LocalDate.of(2024, 2, 28))));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.YEAR, LocalDate.of(2024, 6, 15), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.none()));

        assertEquals(366, view.calendarDays().size());
        assertEquals(LocalDate.of(2024, 1, 1), view.calendarDays().get(0).date());
        assertEquals(LocalDate.of(2024, 12, 31), view.calendarDays().get(365).date());
        DailyTotal leapDay = view.calendarDays().get(59);
        assertEquals(LocalDate.of(2024, 2, 29), leapDay.date());
        assertEquals(500L, leapDay.expenseCent());
        assertEquals(300L, view.buckets().get(1).incomeCent());
        assertEquals(500L, view.buckets().get(1).expenseCent());
        assertEquals(500L, view.calendarMaxCent());
    }

    @Test
    void calendarAlwaysCoversWholeAnchorYearWhilePeriodStaysMonth() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 100L, BillType.EXPENSE, LocalDate.of(2026, 1, 10)),
                bill(ID_B, 200L, BillType.EXPENSE, LocalDate.of(2026, 11, 15))));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.MONTH, LocalDate.of(2026, 11, 15), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.none()));

        assertEquals(new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)),
                view.periodRange());
        assertEquals(200L, view.expenseCent());
        assertEquals(365, view.calendarDays().size());
        assertEquals(100L, daily(view, LocalDate.of(2026, 1, 10)).expenseCent());
        assertEquals(200L, daily(view, LocalDate.of(2026, 11, 15)).expenseCent());
        assertEquals(1, view.list().size());
        assertEquals(200L, view.calendarMaxCent());
    }

    @Test
    void periodSelectionFiltersListByBucketAndTemporaryType() {
        LocalDate day = LocalDate.of(2026, 11, 15);
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 1000L, BillType.INCOME, LocalDate.of(2026, 11, 10)),
                bill(ID_B, 500L, BillType.EXPENSE, LocalDate.of(2026, 11, 10)),
                bill(ID_C, 2000L, BillType.INCOME, LocalDate.of(2026, 11, 17))));
        DateRange bucket = new DateRange(LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.MONTH, day, CalendarMetric.EXPENSE, BillQuery.none(),
                        SelectionState.period(bucket, BillType.INCOME)));

        assertEquals(3000L, view.incomeCent());
        assertEquals(500L, view.expenseCent());
        assertEquals(bucket, view.selectedRange());
        assertEquals(BillType.INCOME, view.selectedTemporaryType());
        assertEquals(1, view.list().size());
        assertEquals(LocalDate.of(2026, 11, 17),
                view.list().get(0).occurredAt().toLocalDate());
        assertTrue(view.highlight().isEmpty());
    }

    @Test
    void calendarMetricSelectsIncomeExpenseOrTotal() {
        LocalDate anchor = LocalDate.of(2026, 11, 15);
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 300L, BillType.INCOME, LocalDate.of(2026, 11, 10)),
                bill(ID_B, 500L, BillType.EXPENSE, LocalDate.of(2026, 11, 10)),
                bill(ID_C, 700L, BillType.EXPENSE, LocalDate.of(2026, 11, 11))));

        assertEquals(300L, calendarMax(snapshot, anchor, CalendarMetric.INCOME));
        assertEquals(700L, calendarMax(snapshot, anchor, CalendarMetric.EXPENSE));
        assertEquals(800L, calendarMax(snapshot, anchor, CalendarMetric.TOTAL));

        StatisticsView total = calculate(snapshot, anchor, CalendarMetric.TOTAL);
        assertEquals(800L, daily(total, LocalDate.of(2026, 11, 10))
                .metricValue(CalendarMetric.TOTAL));
        assertEquals(500L, daily(total, LocalDate.of(2026, 11, 10))
                .metricValue(CalendarMetric.EXPENSE));
    }

    @Test
    void publicFiltersApplyToBucketsCalendarAndShares() {
        LocalDate anchor = LocalDate.of(2026, 11, 15);
        LocalDate day = LocalDate.of(2026, 11, 10);
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 500L, BillType.EXPENSE, day, QueryFixtures.FOOD),
                bill(ID_B, 1000L, BillType.EXPENSE, day, QueryFixtures.SHOPPING),
                bill(ID_C, 300L, BillType.INCOME, day, QueryFixtures.SALARY)));
        BillQuery foodOnly = new BillQuery(null, QueryFixtures.FOOD, List.of(), null, null);

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.MONTH, anchor, CalendarMetric.EXPENSE, foodOnly,
                        SelectionState.day(day)));

        assertEquals(0L, view.incomeCent());
        assertEquals(500L, view.expenseCent());
        assertEquals(500L, daily(view, day).expenseCent());
        assertEquals(1.0, view.highlight().orElseThrow().expense().ratio(), 1e-9);
        assertEquals(0.0, view.highlight().orElseThrow().income().ratio());
    }

    @Test
    void rejectsPeriodSelectionThatIsNotACurrentBucket() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of());
        StatisticsContext context = context(ViewMode.MONTH, LocalDate.of(2026, 11, 15),
                CalendarMetric.EXPENSE, BillQuery.none(),
                SelectionState.period(
                        new DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2)), null));

        assertThrows(IllegalArgumentException.class, () -> service.calculate(snapshot, context));
    }

    @Test
    void rejectsDaySelectionOutsideCurrentPeriod() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of());
        StatisticsContext context = context(ViewMode.MONTH, LocalDate.of(2026, 11, 15),
                CalendarMetric.EXPENSE, BillQuery.none(),
                SelectionState.day(LocalDate.of(2026, 3, 1)));

        assertThrows(IllegalArgumentException.class, () -> service.calculate(snapshot, context));
    }

    @Test
    void rejectsNullSnapshotContextOrQueryService() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of());
        StatisticsContext context = context(ViewMode.MONTH, LocalDate.of(2026, 11, 15),
                CalendarMetric.EXPENSE, BillQuery.none(), SelectionState.none());

        assertThrows(NullPointerException.class, () -> service.calculate(null, context));
        assertThrows(NullPointerException.class, () -> service.calculate(snapshot, null));
        assertThrows(NullPointerException.class, () -> new DefaultStatisticsService(null));
    }

    @Test
    void returnsImmutableCollections() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 1000L, BillType.EXPENSE, LocalDate.of(2026, 11, 10))));

        StatisticsView view = calculate(snapshot, LocalDate.of(2026, 11, 15),
                CalendarMetric.EXPENSE);

        assertThrows(UnsupportedOperationException.class, () -> view.buckets().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.calendarDays().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.list().clear());
    }

    @Test
    void dateOnlyBillsAggregateOnTheirOccurredDay() {
        Bill dateOnly = QueryFixtures.bill().id(ID_A).amountCent(1200L)
                .dateOnly(LocalDate.of(2026, 11, 16)).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(dateOnly));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.MONTH, LocalDate.of(2026, 11, 15), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.none()));

        assertEquals(1200L, daily(view, LocalDate.of(2026, 11, 16)).expenseCent());
        assertEquals(1200L, view.expenseCent());
        assertEquals(1, view.list().size());
        assertEquals(TimePrecision.DATE, view.list().get(0).timePrecision());
    }

    @Test
    void crossYearWeekCountsAllSevenDaysButKeepsCalendarInAnchorYear() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(
                bill(ID_A, 100L, BillType.EXPENSE, LocalDate.of(2025, 12, 29)),
                bill(ID_B, 300L, BillType.INCOME, LocalDate.of(2026, 1, 2))));

        StatisticsView view = service.calculate(snapshot,
                context(ViewMode.WEEK, LocalDate.of(2025, 12, 31), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.none()));

        assertEquals(new DateRange(LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 5)),
                view.periodRange());
        assertEquals(7, view.buckets().size());
        assertEquals(300L, view.incomeCent());
        assertEquals(100L, view.expenseCent());
        assertEquals(365, view.calendarDays().size());
        assertEquals(100L, daily(view, LocalDate.of(2025, 12, 29)).expenseCent());
        assertEquals(2, view.list().size());

        StatisticsView dayView = service.calculate(snapshot,
                context(ViewMode.WEEK, LocalDate.of(2025, 12, 31), CalendarMetric.EXPENSE,
                        BillQuery.none(), SelectionState.day(LocalDate.of(2026, 1, 2))));

        DayHighlight highlight = dayView.highlight().orElseThrow();
        assertEquals(4, highlight.bucketIndex());
        assertEquals(1.0, highlight.income().ratio(), 1e-9);
        assertEquals(0.0, highlight.expense().ratio());
        assertEquals(new DateRange(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 3)),
                dayView.selectedRange());
    }

    private AppSnapshot marchSnapshot() {
        return QueryFixtures.snapshot(List.of(
                bill(ID_A, 100000L, BillType.INCOME, LocalDate.of(2026, 3, 1)),
                bill(ID_B, 10000L, BillType.EXPENSE, LocalDate.of(2026, 3, 1)),
                bill(ID_C, 400000L, BillType.INCOME, LocalDate.of(2026, 3, 2)),
                bill(ID_D, 190000L, BillType.EXPENSE, LocalDate.of(2026, 3, 2))));
    }

    private StatisticsView calculate(AppSnapshot snapshot, LocalDate anchor, CalendarMetric metric) {
        return service.calculate(snapshot, context(ViewMode.MONTH, anchor, metric,
                BillQuery.none(), SelectionState.none()));
    }

    private long calendarMax(AppSnapshot snapshot, LocalDate anchor, CalendarMetric metric) {
        return calculate(snapshot, anchor, metric).calendarMaxCent();
    }

    private static DailyTotal daily(StatisticsView view, LocalDate date) {
        return view.calendarDays().stream()
                .filter(day -> day.date().equals(date))
                .findFirst()
                .orElseThrow();
    }

    private static StatisticsContext context(ViewMode mode, LocalDate anchor, CalendarMetric metric,
                                             BillQuery query, SelectionState selection) {
        return new StatisticsContext(mode, anchor, metric, query, selection);
    }

    private static Bill bill(String id, long amountCent, BillType type, LocalDate date) {
        return bill(id, amountCent, type, date,
                type == BillType.INCOME ? QueryFixtures.SALARY : QueryFixtures.FOOD);
    }

    private static Bill bill(String id, long amountCent, BillType type, LocalDate date,
                             UUID categoryId) {
        return QueryFixtures.bill().id(id).amountCent(amountCent).type(type)
                .category(categoryId).occurredAt(date.atTime(12, 0)).build();
    }
}
