package com.starflow.domain.statistics;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.starflow.domain.enums.ViewMode;

/** 周期范围与柱桶的唯一算法来源。 */
public final class PeriodBuckets {
    private static final int YEAR_MONTHS = 12;
    private static final int WEEK_DAYS = 7;

    private PeriodBuckets() {
    }

    public static LocalDate weekStart(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static DateRange periodRange(ChartGranularity mode, LocalDate anchorDate) {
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
            case DAY -> DateRange.singleDay(anchorDate);
        };
    }

    public static DateRange periodRange(ViewMode mode, LocalDate anchorDate) {
        return periodRange(ChartGranularity.from(mode), anchorDate);
    }

    /** 生成未裁剪周期桶。 */
    public static List<PeriodBucket> buckets(ChartGranularity mode, LocalDate anchorDate) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(anchorDate, "anchorDate");
        return List.copyOf(switch (mode) {
            case YEAR -> yearBuckets(anchorDate.withDayOfYear(1));
            case MONTH -> monthBuckets(anchorDate.withDayOfMonth(1));
            case WEEK -> weekBuckets(weekStart(anchorDate));
            case DAY -> List.of(bucket(anchorDate, anchorDate.plusDays(1)));
        });
    }

    public static List<PeriodBucket> buckets(ViewMode mode, LocalDate anchorDate) {
        return buckets(ChartGranularity.from(mode), anchorDate);
    }

    /**
     * 返回与 effectiveOuter 交集裁剪后的连续桶；完全在外的桶剔除。
     */
    public static PeriodWindow windowWithinOuter(ChartGranularity mode, LocalDate anchorDate,
                                                 DateRange effectiveOuter) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(effectiveOuter, "effectiveOuter");
        DateRange raw = periodRange(mode, anchorDate);
        DateRange clipped = raw.intersect(effectiveOuter);
        if (clipped == null) {
            throw new IllegalArgumentException("周期范围与外层范围没有交集。");
        }
        List<PeriodBucket> clippedBuckets = new ArrayList<>();
        for (PeriodBucket bucket : buckets(mode, anchorDate)) {
            DateRange intersection = bucket.range().intersect(effectiveOuter);
            if (intersection != null) {
                clippedBuckets.add(new PeriodBucket(bucket.key(), intersection, bucket.label()));
            }
        }
        boolean canPrev = raw.startInclusive().isAfter(effectiveOuter.startInclusive());
        boolean canNext = raw.endExclusive().isBefore(effectiveOuter.endExclusive());
        return new PeriodWindow(mode, raw, clipped,
                title(mode, anchorDate), navLabel(mode, anchorDate, raw),
                canPrev, canNext, List.copyOf(clippedBuckets));
    }

    /** 找到包含该日期的桶下标，未命中返回 -1。 */
    public static int indexOf(List<PeriodBucket> buckets, LocalDate date) {
        for (int index = 0; index < buckets.size(); index++) {
            if (buckets.get(index).range().contains(date)) {
                return index;
            }
        }
        return -1;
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
            LocalDate end = nextMonday.isBefore(monthEnd) ? nextMonday : monthEnd;
            buckets.add(bucket(cursor, end));
            cursor = end;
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

    private static String rangeLabel(LocalDate start, LocalDate end) {
        if (end.equals(start.plusDays(1))) {
            return dayLabel(start);
        }
        return dayLabel(start) + "–" + dayLabel(end.minusDays(1));
    }

    private static String dayLabel(LocalDate date) {
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }

    private static String title(ChartGranularity mode, LocalDate anchor) {
        return switch (mode) {
            case YEAR -> anchor.getYear() + "年";
            case MONTH -> anchor.getYear() + "年" + anchor.getMonthValue() + "月";
            case WEEK -> dayLabel(weekStart(anchor)) + "–" + dayLabel(weekStart(anchor).plusDays(6));
            case DAY -> anchor + " 单日";
        };
    }

    private static String navLabel(ChartGranularity mode, LocalDate anchor, DateRange raw) {
        return switch (mode) {
            case YEAR -> Integer.toString(anchor.getYear());
            case MONTH -> "%d-%02d".formatted(anchor.getYear(), anchor.getMonthValue());
            case WEEK -> "%s ~ %s".formatted(raw.startInclusive(), raw.endExclusive().minusDays(1));
            case DAY -> anchor.toString();
        };
    }
}
