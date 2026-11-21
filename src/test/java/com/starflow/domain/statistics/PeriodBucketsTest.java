package com.starflow.domain.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.ViewMode;

class PeriodBucketsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 16);
    private static final LocalDate NOVEMBER_FIRST = LocalDate.of(2026, 11, 1);

    @Test
    void weekStartReturnsPreviousOrSameMonday() {
        assertEquals(MONDAY, PeriodBuckets.weekStart(MONDAY));
        assertEquals(MONDAY, PeriodBuckets.weekStart(LocalDate.of(2026, 11, 18)));
        assertEquals(MONDAY, PeriodBuckets.weekStart(LocalDate.of(2026, 11, 22)));
        assertEquals(DayOfWeek.MONDAY, PeriodBuckets.weekStart(LocalDate.of(2026, 11, 18)).getDayOfWeek());
    }

    @Test
    void periodRangeFollowsMode() {
        assertEquals(new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)),
                PeriodBuckets.periodRange(ViewMode.YEAR, LocalDate.of(2026, 3, 10)));
        assertEquals(new DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 4, 1)),
                PeriodBuckets.periodRange(ViewMode.MONTH, LocalDate.of(2026, 3, 31)));
        assertEquals(new DateRange(MONDAY, LocalDate.of(2026, 11, 23)),
                PeriodBuckets.periodRange(ViewMode.WEEK, LocalDate.of(2026, 11, 18)));
    }

    @Test
    void yearBucketsSplitIntoTwelveMonthsAndCoverWholeYear() {
        LocalDate anchor = LocalDate.of(2026, 3, 10);
        DateRange year = PeriodBuckets.periodRange(ViewMode.YEAR, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.YEAR, anchor);

        assertEquals(12, buckets.size());
        assertEquals("1月", buckets.get(0).label());
        assertEquals("3月", buckets.get(2).label());
        assertEquals("12月", buckets.get(11).label());
        assertEquals(new DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 4, 1)),
                buckets.get(2).range());
        assertPartition(year, buckets);
    }

    @Test
    void monthBucketsSplitOnMondaysAndClipToMonth() {
        LocalDate anchor = LocalDate.of(2026, 11, 18);
        DateRange month = PeriodBuckets.periodRange(ViewMode.MONTH, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.MONTH, anchor);

        assertEquals(6, buckets.size());
        assertEquals(new DateRange(NOVEMBER_FIRST, LocalDate.of(2026, 11, 2)), buckets.get(0).range());
        assertEquals("11/1", buckets.get(0).label());
        assertEquals(new DateRange(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 9)),
                buckets.get(1).range());
        assertEquals("11/2–11/8", buckets.get(1).label());
        assertEquals(new DateRange(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1)),
                buckets.get(5).range());
        assertEquals("11/30", buckets.get(5).label());
        assertPartition(month, buckets);
    }

    @Test
    void monthStartingOnMondayHasNoSingleDayPrefix() {
        LocalDate anchor = LocalDate.of(2026, 6, 15);
        DateRange month = PeriodBuckets.periodRange(ViewMode.MONTH, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.MONTH, anchor);

        assertEquals(new DateRange(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 8)),
                buckets.get(0).range());
        assertEquals("6/1–6/7", buckets.get(0).label());
        assertPartition(month, buckets);
    }

    @Test
    void leapYearFebruaryBucketsCoverTwentyNineDays() {
        LocalDate anchor = LocalDate.of(2024, 2, 10);
        DateRange february = PeriodBuckets.periodRange(ViewMode.MONTH, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.MONTH, anchor);

        assertEquals(29, february.dayCount());
        assertEquals(29, buckets.stream().mapToLong(bucket -> bucket.range().dayCount()).sum());
        assertEquals(new DateRange(LocalDate.of(2024, 2, 26), LocalDate.of(2024, 3, 1)),
                buckets.get(buckets.size() - 1).range());
        assertEquals("2/26–2/29", buckets.get(buckets.size() - 1).label());
        assertTrue(buckets.get(buckets.size() - 1).range()
                .contains(LocalDate.of(2024, 2, 29)));
        assertPartition(february, buckets);
    }

    @Test
    void weekBucketsAreSevenConsecutiveDays() {
        LocalDate anchor = LocalDate.of(2026, 11, 18);
        DateRange week = PeriodBuckets.periodRange(ViewMode.WEEK, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.WEEK, anchor);

        assertEquals(7, buckets.size());
        assertEquals(new DateRange(MONDAY, LocalDate.of(2026, 11, 17)), buckets.get(0).range());
        assertEquals("11/16", buckets.get(0).label());
        assertEquals(new DateRange(LocalDate.of(2026, 11, 22), LocalDate.of(2026, 11, 23)),
                buckets.get(6).range());
        assertPartition(week, buckets);
    }

    @Test
    void crossYearWeekKeepsSevenFullDays() {
        LocalDate anchor = LocalDate.of(2025, 12, 31);
        DateRange week = PeriodBuckets.periodRange(ViewMode.WEEK, anchor);

        List<PeriodBucket> buckets = PeriodBuckets.buckets(ViewMode.WEEK, anchor);

        assertEquals(new DateRange(LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 5)), week);
        assertEquals(7, buckets.size());
        assertEquals(LocalDate.of(2025, 12, 29), buckets.get(0).range().startInclusive());
        assertEquals(LocalDate.of(2026, 1, 4), buckets.get(6).range().startInclusive());
        assertEquals("1/4", buckets.get(6).label());
        assertPartition(week, buckets);
    }

    @Test
    void bucketKeysAreStartDatesInIsoForm() {
        for (ViewMode mode : ViewMode.values()) {
            for (PeriodBucket bucket : PeriodBuckets.buckets(mode, LocalDate.of(2026, 11, 18))) {
                assertEquals(bucket.range().startInclusive().toString(), bucket.key());
                assertTrue(bucket.range().dayCount() > 0);
            }
        }
    }

    @Test
    void rejectsNullArguments() {
        LocalDate date = LocalDate.of(2026, 11, 18);

        assertThrows(NullPointerException.class, () -> PeriodBuckets.weekStart(null));
        assertThrows(NullPointerException.class, () -> PeriodBuckets.periodRange(null, date));
        assertThrows(NullPointerException.class, () -> PeriodBuckets.periodRange(ViewMode.YEAR, null));
        assertThrows(NullPointerException.class, () -> PeriodBuckets.buckets(null, date));
        assertThrows(NullPointerException.class, () -> PeriodBuckets.buckets(ViewMode.YEAR, null));
    }

    /**
     * 桶必须按时间连续、互不重叠、完整覆盖周期，且每天恰好属于一个桶。
     */
    private static void assertPartition(DateRange period, List<PeriodBucket> buckets) {
        LocalDate cursor = period.startInclusive();
        for (PeriodBucket bucket : buckets) {
            assertEquals(cursor, bucket.range().startInclusive());
            assertTrue(bucket.range().endExclusive().isAfter(bucket.range().startInclusive()));
            cursor = bucket.range().endExclusive();
        }
        assertEquals(period.endExclusive(), cursor);
        for (LocalDate date = period.startInclusive();
                date.isBefore(period.endExclusive()); date = date.plusDays(1)) {
            LocalDate current = date;
            long matches = buckets.stream()
                    .filter(bucket -> bucket.range().contains(current))
                    .count();
            assertEquals(1, matches, "日期必须恰好属于一个桶：" + current);
        }
        assertEquals(period.dayCount(),
                buckets.stream().mapToLong(bucket -> bucket.range().dayCount()).sum());
    }
}
