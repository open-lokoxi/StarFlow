package com.starflow.domain.statistics;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.starflow.domain.enums.ViewMode;

/**
 * 周期范围与柱桶的唯一算法来源，柱图、日历和列表都从这里取范围。
 * 周规则固定为周一到周日；月模式按“下一个周一”切分并裁到当月，
 * 因此桶之间不重叠，桶的并集恰好等于当月。
 */
public final class PeriodBuckets {

    private static final int YEAR_MONTHS = 12;
    private static final int WEEK_DAYS = 7;

    private PeriodBuckets() {
    }

    /**
     * 返回该日期所在周的周一，周日会回退六天。
     */
    public static LocalDate weekStart(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * 当前模式与锚点决定的主周期范围：年、月或完整一周。
     */
    public static DateRange periodRange(ViewMode mode, LocalDate anchorDate) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(anchorDate, "anchorDate");
        return switch (mode) {
            case YEAR -> {
                LocalDate start = anchorDate.withDayOfYear(1);
                yield new DateRange(start, start.plusYears(1));
            }
            case MONTH -> {
                LocalDate start = anchorDate.withDayOfMonth(1);
                yield new DateRange(start, start.plusMonths(1));
            }
            case WEEK -> {
                LocalDate start = weekStart(anchorDate);
                yield new DateRange(start, start.plusDays(WEEK_DAYS));
            }
        };
    }

    /**
     * 按模式生成柱桶：年 12 个月桶、月按周切分、周 7 个日桶。
     * 返回列表按时间升序且不可变。
     */
    public static List<PeriodBucket> buckets(ViewMode mode, LocalDate anchorDate) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(anchorDate, "anchorDate");
        List<PeriodBucket> buckets = switch (mode) {
            case YEAR -> yearBuckets(anchorDate.withDayOfYear(1));
            case MONTH -> monthBuckets(anchorDate.withDayOfMonth(1));
            case WEEK -> weekBuckets(weekStart(anchorDate));
        };
        return List.copyOf(buckets);
    }

    private static List<PeriodBucket> yearBuckets(LocalDate yearStart) {
        List<PeriodBucket> buckets = new ArrayList<>(YEAR_MONTHS);
        LocalDate cursor = yearStart;
        for (int month = 1; month <= YEAR_MONTHS; month++) {
            LocalDate end = cursor.plusMonths(1);
            buckets.add(new PeriodBucket(cursor.toString(), new DateRange(cursor, end), month + "月"));
            cursor = end;
        }
        return buckets;
    }

    private static List<PeriodBucket> monthBuckets(LocalDate monthStart) {
        LocalDate monthEnd = monthStart.plusMonths(1);
        List<PeriodBucket> buckets = new ArrayList<>();
        LocalDate cursor = monthStart;
        while (cursor.isBefore(monthEnd)) {
            LocalDate nextMonday = cursor.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
            LocalDate bucketEnd = nextMonday.isBefore(monthEnd) ? nextMonday : monthEnd;
            buckets.add(bucket(cursor, bucketEnd));
            cursor = bucketEnd;
        }
        return buckets;
    }

    private static List<PeriodBucket> weekBuckets(LocalDate weekStart) {
        List<PeriodBucket> buckets = new ArrayList<>(WEEK_DAYS);
        for (int offset = 0; offset < WEEK_DAYS; offset++) {
            LocalDate start = weekStart.plusDays(offset);
            buckets.add(bucket(start, start.plusDays(1)));
        }
        return buckets;
    }

    private static PeriodBucket bucket(LocalDate start, LocalDate end) {
        return new PeriodBucket(start.toString(), new DateRange(start, end), rangeLabel(start, end));
    }

    /**
     * 单日显示“11/1”，多日显示“11/2–11/8”；月桶不跨月，因此标签不需要年份。
     */
    private static String rangeLabel(LocalDate start, LocalDate end) {
        if (end.equals(start.plusDays(1))) {
            return dayLabel(start);
        }
        return dayLabel(start) + "–" + dayLabel(end.minusDays(1));
    }

    private static String dayLabel(LocalDate date) {
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }
}
