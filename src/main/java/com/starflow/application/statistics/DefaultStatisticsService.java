package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.starflow.application.query.BillView;
import com.starflow.application.query.QueryService;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.AmountShare;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.DayHighlight;
import com.starflow.domain.statistics.PeriodBucket;
import com.starflow.domain.statistics.PeriodBuckets;
import com.starflow.domain.statistics.StatisticsAmounts;

/**
 * 首版统计实现：线性扫描一次公共筛选结果，再按周期桶与自然年聚合。
 * 不缓存、不写回快照；金额全程使用 long 并检查溢出，只有绘制比例才转 double。
 */
public final class DefaultStatisticsService implements StatisticsService {

    private static final int INCOME_INDEX = 0;
    private static final int EXPENSE_INDEX = 1;
    private static final int AMOUNT_PAIR = 2;

    private final QueryService queryService;

    public DefaultStatisticsService(QueryService queryService) {
        this.queryService = Objects.requireNonNull(queryService, "queryService");
    }

    @Override
    public StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(context, "context");

        DateRange periodRange = PeriodBuckets.periodRange(context.mode(), context.anchorDate());
        DateRange calendarRange = PeriodBuckets.periodRange(ViewMode.YEAR, context.anchorDate());
        List<PeriodBucket> periodBuckets = PeriodBuckets.buckets(context.mode(), context.anchorDate());

        List<BillView> base = queryService.query(snapshot, context.query(), null, null);
        Map<LocalDate, long[]> amountsByDate = aggregateByDate(base);

        List<BucketTotal> bucketTotals = aggregateBuckets(amountsByDate, periodBuckets);
        long incomeCent = 0;
        long expenseCent = 0;
        for (BucketTotal total : bucketTotals) {
            incomeCent = Math.addExact(incomeCent, total.incomeCent());
            expenseCent = Math.addExact(expenseCent, total.expenseCent());
        }

        List<DailyTotal> calendarDays = buildCalendarDays(calendarRange, amountsByDate);
        long calendarMaxCent = 0;
        for (DailyTotal day : calendarDays) {
            calendarMaxCent = Math.max(calendarMaxCent, day.metricValue(context.metric()));
        }

        ResolvedSelection selection = resolveSelection(context.selection(), periodRange, periodBuckets);
        List<BillView> list = queryService.query(snapshot, context.query(),
                selection.range(), selection.temporaryType());

        DayHighlight dayHighlight = null;
        if (context.selection() instanceof SelectionState.Day day) {
            dayHighlight = buildHighlight(day.date(), amountsByDate, bucketTotals);
        }

        return new StatisticsView(context.mode(), context.anchorDate(), context.metric(),
                periodRange, calendarRange, incomeCent, expenseCent,
                StatisticsAmounts.balance(incomeCent, expenseCent),
                bucketTotals, calendarDays, calendarMaxCent,
                selection.range(), selection.temporaryType(), list, dayHighlight);
    }

    private static Map<LocalDate, long[]> aggregateByDate(List<BillView> bills) {
        Map<LocalDate, long[]> amountsByDate = new HashMap<>();
        for (BillView bill : bills) {
            long[] amounts = amountsByDate.computeIfAbsent(
                    bill.occurredAt().toLocalDate(), ignored -> new long[AMOUNT_PAIR]);
            int index = bill.type() == BillType.INCOME ? INCOME_INDEX : EXPENSE_INDEX;
            amounts[index] = Math.addExact(amounts[index], bill.amountCent());
        }
        return amountsByDate;
    }

    private static List<BucketTotal> aggregateBuckets(Map<LocalDate, long[]> amountsByDate,
                                                      List<PeriodBucket> buckets) {
        List<BucketTotal> totals = new ArrayList<>(buckets.size());
        for (PeriodBucket bucket : buckets) {
            long[] amounts = sumRange(amountsByDate, bucket.range());
            totals.add(new BucketTotal(bucket, amounts[INCOME_INDEX], amounts[EXPENSE_INDEX]));
        }
        return List.copyOf(totals);
    }

    private static List<DailyTotal> buildCalendarDays(DateRange calendarRange,
                                                      Map<LocalDate, long[]> amountsByDate) {
        List<DailyTotal> days = new ArrayList<>((int) calendarRange.dayCount());
        LocalDate cursor = calendarRange.startInclusive();
        while (cursor.isBefore(calendarRange.endExclusive())) {
            long[] amounts = amountsByDate.get(cursor);
            days.add(new DailyTotal(cursor,
                    amounts == null ? 0 : amounts[INCOME_INDEX],
                    amounts == null ? 0 : amounts[EXPENSE_INDEX]));
            cursor = cursor.plusDays(1);
        }
        return List.copyOf(days);
    }

    private static long[] sumRange(Map<LocalDate, long[]> amountsByDate, DateRange range) {
        long incomeCent = 0;
        long expenseCent = 0;
        LocalDate cursor = range.startInclusive();
        while (cursor.isBefore(range.endExclusive())) {
            long[] amounts = amountsByDate.get(cursor);
            if (amounts != null) {
                incomeCent = Math.addExact(incomeCent, amounts[INCOME_INDEX]);
                expenseCent = Math.addExact(expenseCent, amounts[EXPENSE_INDEX]);
            }
            cursor = cursor.plusDays(1);
        }
        return new long[] {incomeCent, expenseCent};
    }

    /**
     * 选区必须与当前周期一致：柱选区的范围要等于某个真实桶，日选区要落在周期内。
     * 不一致通常意味着页面状态与周期切换不同步，直接失败而不是静默展示错数据。
     */
    private static ResolvedSelection resolveSelection(SelectionState selection, DateRange periodRange,
                                                      List<PeriodBucket> periodBuckets) {
        return switch (selection) {
            case SelectionState.None ignored -> new ResolvedSelection(periodRange, null);
            case SelectionState.Period period -> {
                boolean knownBucket = periodBuckets.stream()
                        .anyMatch(bucket -> bucket.range().equals(period.range()));
                if (!knownBucket) {
                    throw new IllegalArgumentException("选区范围不属于当前周期的柱桶。");
                }
                yield new ResolvedSelection(period.range(), period.temporaryType());
            }
            case SelectionState.Day day -> {
                if (!periodRange.contains(day.date())) {
                    throw new IllegalArgumentException("选中的日期不在当前统计周期内。");
                }
                yield new ResolvedSelection(
                        new DateRange(day.date(), day.date().plusDays(1)), null);
            }
        };
    }

    private static DayHighlight buildHighlight(LocalDate date, Map<LocalDate, long[]> amountsByDate,
                                               List<BucketTotal> bucketTotals) {
        for (int index = 0; index < bucketTotals.size(); index++) {
            BucketTotal total = bucketTotals.get(index);
            if (total.bucket().range().contains(date)) {
                long[] amounts = amountsByDate.get(date);
                long dayIncome = amounts == null ? 0 : amounts[INCOME_INDEX];
                long dayExpense = amounts == null ? 0 : amounts[EXPENSE_INDEX];
                return new DayHighlight(date, index,
                        new AmountShare(dayIncome, total.incomeCent()),
                        new AmountShare(dayExpense, total.expenseCent()));
            }
        }
        throw new IllegalStateException("选中日期没有对应的周期桶：" + date);
    }

    private record ResolvedSelection(DateRange range, BillType temporaryType) {
    }
}
