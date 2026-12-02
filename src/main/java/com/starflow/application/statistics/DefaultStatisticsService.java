package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.query.BillView;
import com.starflow.application.query.DateGroupView;
import com.starflow.application.query.QueryService;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.AmountShare;
import com.starflow.domain.statistics.AmountSummary;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.ChartGranularity;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.DayHighlight;
import com.starflow.domain.statistics.PeriodBucket;
import com.starflow.domain.statistics.PeriodBuckets;
import com.starflow.domain.statistics.PeriodWindow;

/** 单一快照、单一查询服务驱动的统计实现。 */
public final class DefaultStatisticsService implements StatisticsService {
    private final QueryService queryService;

    public DefaultStatisticsService(QueryService queryService) {
        this.queryService = Objects.requireNonNull(queryService, "queryService");
    }

    @Override
    public StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context, LocalDate today) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(today, "today");

        DateRange effectiveOuter = effectiveOuter(snapshot, context.outerRange(), today);
        long spanDays = effectiveOuter.dayCount();
        boolean singleDay = spanDays == 1;
        ChartGranularity auto = ChartGranularity.autoForSpanDays(spanDays);
        ChartGranularity granularity = singleDay ? ChartGranularity.DAY
                : context.granularityOverride() == null ? auto
                : ChartGranularity.from(context.granularityOverride());
        LocalDate anchor = clamp(context.anchorDate(), effectiveOuter);
        PeriodWindow window = PeriodBuckets.windowWithinOuter(granularity, anchor, effectiveOuter);

        BillQuery query = context.query();
        List<BillView> summaryBills = queryService.query(snapshot, query.withoutTypes(),
                effectiveOuter, BillSortKey.OCCURRED_DESC);
        AmountSummary outerSummary = summarize(summaryBills);

        List<BillView> bucketSource = queryService.query(snapshot, query.withoutTypes(),
                window.clippedRange(), BillSortKey.OCCURRED_DESC);
        List<BucketTotal> buckets = aggregateBuckets(bucketSource, window.buckets());

        DateRange calendarRange = new DateRange(anchor.withDayOfYear(1), anchor.withDayOfYear(1).plusYears(1));
        DateRange calendarEffective = calendarRange.intersect(effectiveOuter);
        List<BillView> calendarBills = calendarEffective == null ? List.of()
                : queryService.query(snapshot, query, calendarEffective, BillSortKey.OCCURRED_DESC);
        List<DailyTotal> calendarDays = buildCalendarDays(calendarRange, calendarEffective, calendarBills,
                today);

        SelectionState selection = context.selection() == null ? SelectionState.none() : context.selection();
        DateRange activeRange = switch (selection) {
            case SelectionState.None ignored -> window.clippedRange();
            case SelectionState.Bar bar -> bar.range().intersect(effectiveOuter);
            case SelectionState.Day day -> DateRange.singleDay(day.date());
        };
        if (activeRange == null) {
            activeRange = window.clippedRange();
        }
        List<BillView> list = queryService.query(snapshot, query, activeRange, context.sortKey());
        AmountSummary subSummary = summarize(list);
        boolean flatMode = context.sortKey().isFlatAmountSort();
        List<DateGroupView> groups = flatMode ? List.of() : groupByDate(list);

        DayHighlight highlight = selection instanceof SelectionState.Day day
                ? highlight(day.date(), queryService.query(snapshot, query, window.clippedRange(),
                        BillSortKey.OCCURRED_DESC), buckets) : null;
        int rawPeriodCount = queryService.query(snapshot, BillQuery.none(),
                window.clippedRange(), BillSortKey.OCCURRED_DESC).size();

        long maxIncome = 0;
        long maxExpense = 0;
        long maxMetric = 0;
        for (DailyTotal day : calendarDays) {
            if (day.date().isAfter(today) || calendarEffective == null
                    || !calendarEffective.contains(day.date())) {
                continue;
            }
            long netIncome = Math.max(0, day.incomeCent() - day.expenseCent());
            long netExpense = Math.max(0, day.expenseCent() - day.incomeCent());
            maxIncome = Math.max(maxIncome, netIncome);
            maxExpense = Math.max(maxExpense, netExpense);
            long metricValue = switch (query.derivedCalendarMetric()) {
                case INCOME -> day.incomeCent();
                case EXPENSE -> day.expenseCent();
                case TOTAL -> Math.abs(day.incomeCent() - day.expenseCent());
            };
            maxMetric = Math.max(maxMetric, metricValue);
        }

        return new StatisticsView(snapshot.revision(), effectiveOuter, context.outerRange() != null,
                spanDays, auto, granularity, !singleDay && context.granularityOverride() == null,
                singleDay, anchor, anchor.getYear(), query.derivedCalendarMetric(), window,
                outerSummary, subSummary, buckets, calendarRange, calendarDays, maxMetric,
                maxIncome, maxExpense, activeRange, list, groups, flatMode, highlight,
                rawPeriodCount, !query.isUnfiltered(),
                !query.isUnfiltered() || !(selection instanceof SelectionState.None));
    }

    @Override
    public EntryOverviewView calculateEntryOverview(AppSnapshot snapshot, LocalDate today, int recentLimit) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(today, "today");
        if (recentLimit < 0) {
            throw new IllegalArgumentException("recentLimit 不能为负数。");
        }
        DateRange month = new DateRange(today.withDayOfMonth(1), today.withDayOfMonth(1).plusMonths(1));
        AmountSummary summary = summarize(queryService.query(snapshot, BillQuery.none(), month,
                BillSortKey.OCCURRED_DESC));
        DateRange year = new DateRange(today.withDayOfYear(1), today.withDayOfYear(1).plusYears(1));
        List<BillView> yearBills = queryService.query(snapshot, BillQuery.none(), year,
                BillSortKey.OCCURRED_DESC);
        long[] monthly = new long[12];
        for (BillView bill : yearBills) {
            if (bill.type() == BillType.EXPENSE) {
                monthly[bill.occurredAt().getMonthValue() - 1] =
                        Math.addExact(monthly[bill.occurredAt().getMonthValue() - 1], bill.amountCent());
            }
        }
        List<Long> monthlyList = new ArrayList<>(12);
        for (long value : monthly) {
            monthlyList.add(value);
        }
        List<BillView> recent = queryService.query(snapshot, BillQuery.none(), null,
                BillSortKey.OCCURRED_DESC).stream().limit(recentLimit).toList();
        return new EntryOverviewView(snapshot.revision(), today.getYear(), today.getMonthValue(),
                summary, monthlyList, recent);
    }

    private static DateRange effectiveOuter(AppSnapshot snapshot, DateRange custom, LocalDate today) {
        if (custom != null) {
            DateRange futureLimit = new DateRange(LocalDate.MIN, today.plusDays(1));
            DateRange intersection = custom.intersect(futureLimit);
            return intersection == null ? DateRange.singleDay(today) : intersection;
        }
        LocalDate earliest = snapshot.data().bills().stream()
                .map(bill -> bill.occurredAt().toLocalDate()).min(LocalDate::compareTo).orElse(today);
        return new DateRange(earliest.isAfter(today) ? today : earliest, today.plusDays(1));
    }

    private static LocalDate clamp(LocalDate anchor, DateRange outer) {
        if (outer.contains(anchor)) {
            return anchor;
        }
        return anchor.isBefore(outer.startInclusive())
                ? outer.startInclusive() : outer.endExclusive().minusDays(1);
    }

    private static AmountSummary summarize(List<BillView> bills) {
        long income = 0;
        long expense = 0;
        for (BillView bill : bills) {
            if (bill.type() == BillType.INCOME) {
                income = Math.addExact(income, bill.amountCent());
            } else {
                expense = Math.addExact(expense, bill.amountCent());
            }
        }
        return AmountSummary.of(income, expense);
    }

    private static List<BucketTotal> aggregateBuckets(List<BillView> bills, List<PeriodBucket> buckets) {
        List<BucketTotal> totals = new ArrayList<>(buckets.size());
        for (PeriodBucket bucket : buckets) {
            long income = 0;
            long expense = 0;
            for (BillView bill : bills) {
                if (bucket.range().contains(bill.occurredAt().toLocalDate())) {
                    if (bill.type() == BillType.INCOME) {
                        income = Math.addExact(income, bill.amountCent());
                    } else {
                        expense = Math.addExact(expense, bill.amountCent());
                    }
                }
            }
            totals.add(new BucketTotal(bucket, income, expense));
        }
        return List.copyOf(totals);
    }

    private static List<DailyTotal> buildCalendarDays(DateRange calendarRange, DateRange effective,
                                                      List<BillView> bills, LocalDate today) {
        Map<LocalDate, long[]> amounts = new HashMap<>();
        for (BillView bill : bills) {
            LocalDate date = bill.occurredAt().toLocalDate();
            long[] pair = amounts.computeIfAbsent(date, ignored -> new long[2]);
            int index = bill.type() == BillType.INCOME ? 0 : 1;
            pair[index] = Math.addExact(pair[index], bill.amountCent());
        }
        List<DailyTotal> days = new ArrayList<>((int) calendarRange.dayCount());
        for (LocalDate cursor = calendarRange.startInclusive();
             cursor.isBefore(calendarRange.endExclusive()); cursor = cursor.plusDays(1)) {
            if (effective == null || !effective.contains(cursor) || cursor.isAfter(today)) {
                days.add(new DailyTotal(cursor, 0, 0));
            } else {
                long[] pair = amounts.getOrDefault(cursor, new long[2]);
                days.add(new DailyTotal(cursor, pair[0], pair[1]));
            }
        }
        return List.copyOf(days);
    }

    private static List<DateGroupView> groupByDate(List<BillView> bills) {
        Map<LocalDate, List<BillView>> grouped = new LinkedHashMap<>();
        for (BillView bill : bills) {
            grouped.computeIfAbsent(bill.occurredAt().toLocalDate(), ignored -> new ArrayList<>()).add(bill);
        }
        List<DateGroupView> groups = new ArrayList<>();
        for (Map.Entry<LocalDate, List<BillView>> entry : grouped.entrySet()) {
            long expense = entry.getValue().stream().filter(bill -> bill.type() == BillType.EXPENSE)
                    .mapToLong(BillView::amountCent).sum();
            groups.add(new DateGroupView(entry.getKey(), entry.getValue(), expense));
        }
        return List.copyOf(groups);
    }

    private static DayHighlight highlight(LocalDate date, List<BillView> bills, List<BucketTotal> buckets) {
        int index = PeriodBuckets.indexOf(buckets.stream().map(BucketTotal::bucket).toList(), date);
        long income = bills.stream().filter(bill -> bill.type() == BillType.INCOME
                && bill.occurredAt().toLocalDate().equals(date)).mapToLong(BillView::amountCent).sum();
        long expense = bills.stream().filter(bill -> bill.type() == BillType.EXPENSE
                && bill.occurredAt().toLocalDate().equals(date)).mapToLong(BillView::amountCent).sum();
        long bucketIncome = index < 0 ? 0 : buckets.get(index).incomeCent();
        long bucketExpense = index < 0 ? 0 : buckets.get(index).expenseCent();
        return new DayHighlight(date, Math.max(0, index), new AmountShare(income, bucketIncome),
                new AmountShare(expense, bucketExpense));
    }
}
