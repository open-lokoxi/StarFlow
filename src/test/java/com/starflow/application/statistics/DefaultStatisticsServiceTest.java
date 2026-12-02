package com.starflow.application.statistics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.query.DefaultQueryService;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.statistics.AmountSummary;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DateRange;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultStatisticsServiceTest {
    private final LocalDate today = LocalDate.of(2026, 11, 20);

    @Test
    void outerSummaryAndBucketsIgnoreTypeSelection() {
        Category expense = DomainFixtures.category();
        Category income = DomainFixtures.incomeCategory();
        Bill expenseBill = bill(UUID.randomUUID(), expense.id(), 1000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 8, 0));
        Bill incomeBill = bill(UUID.randomUUID(), income.id(), 5000, BillType.INCOME,
                LocalDateTime.of(2026, 11, 2, 9, 0));
        StatisticsView view = calculate(expense, income, List.of(expenseBill, incomeBill),
                new BillQuery(Set.of(BillType.EXPENSE), Set.of(), Set.of(), "", null),
                new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)));

        assertEquals(AmountSummary.of(5000, 1000), view.outerSummary());
        assertEquals(5000, view.buckets().get(1).incomeCent());
        assertEquals(1000, view.buckets().get(1).expenseCent());
        assertEquals(1, view.list().size());
        assertTrue(view.hasAnyActiveFilter());
    }

    @Test
    void daySelectionBuildsHighlightAndSingleDayList() {
        Category expense = DomainFixtures.category();
        Bill dayOne = bill(UUID.randomUUID(), expense.id(), 300, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 8, 0));
        Bill dayTwo = bill(UUID.randomUUID(), expense.id(), 700, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 9, 0));
        StatisticsContext context = new StatisticsContext(
                new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)),
                null, LocalDate.of(2026, 11, 2), BillQuery.none(),
                new SelectionState.Day(LocalDate.of(2026, 11, 2)), BillSortKey.OCCURRED_DESC);
        StatisticsView view = new DefaultStatisticsService(new DefaultQueryService())
                .calculate(snapshot(expense, DomainFixtures.incomeCategory(), List.of(dayOne, dayTwo)),
                        context, today);

        assertEquals(2, view.list().size());
        assertEquals(1.0, view.dayHighlight().expense().ratio(), 0.0001);
        assertEquals(LocalDate.of(2026, 11, 2), view.activeListRange().startInclusive());
        assertEquals(2, view.spanDays());
        assertEquals(ChartGranularity.WEEK, view.effectiveGranularity());
    }

    @Test
    void entryOverviewHasTwelveMonthSlotsAndRecentLimit() {
        Category expense = DomainFixtures.category();
        Bill bill = bill(UUID.randomUUID(), expense.id(), 1200, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 1, 9, 0));
        EntryOverviewView overview = new DefaultStatisticsService(new DefaultQueryService())
                .calculateEntryOverview(snapshot(expense, DomainFixtures.incomeCategory(), List.of(bill)),
                        today, 4);

        assertEquals(12, overview.monthlyExpenseCents12().size());
        assertEquals(1200, overview.monthlyExpenseCents12().get(10));
        assertEquals(1, overview.recentBills().size());
        assertEquals(AmountSummary.of(0, 1200), overview.currentMonthSummary());
    }

    private StatisticsView calculate(Category expense, Category income, List<Bill> bills,
                                     BillQuery query, DateRange outer) {
        StatisticsContext context = new StatisticsContext(outer, ViewMode.MONTH,
                LocalDate.of(2026, 11, 2), query, SelectionState.none(), BillSortKey.OCCURRED_DESC);
        return new DefaultStatisticsService(new DefaultQueryService())
                .calculate(snapshot(expense, income, bills), context, today);
    }

    private static AppSnapshot snapshot(Category expense, Category income, List<Bill> bills) {
        Settings settings = Settings.defaults(DomainFixtures.NOW.toLocalDate(),
                DomainFixtures.defaultCategory().id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, bills,
                List.of(DomainFixtures.defaultCategory(), expense, income),
                List.of(DomainFixtures.tag()), List.of(), settings);
        return new AppSnapshot(1, data, DomainFixtures.CLOCK);
    }

    private static Bill bill(UUID id, UUID categoryId, long amount, BillType type,
                             LocalDateTime occurredAt) {
        return new Bill(id, UUID.randomUUID(), amount, type, occurredAt, TimePrecision.SECOND,
                "测试", categoryId, List.of(), PaymentMethod.WECHAT, "", BillSource.MANUAL,
                null, null, DomainFixtures.NOW, DomainFixtures.NOW);
    }
}
