package com.starflow.domain.statistics;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodBucketsTest {
    @Test
    void monthBucketsCoverOnlyMonthAndKeepContinuous() {
        DateRange outer = new DateRange(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 20));
        PeriodWindow window = PeriodBuckets.windowWithinOuter(
                ChartGranularity.MONTH, LocalDate.of(2026, 11, 15), outer);

        assertEquals(outer, window.clippedRange());
        assertEquals(outer.startInclusive(), window.buckets().getFirst().range().startInclusive());
        assertEquals(outer.endExclusive(), window.buckets().getLast().range().endExclusive());
        LocalDate cursor = outer.startInclusive();
        for (PeriodBucket bucket : window.buckets()) {
            assertEquals(cursor, bucket.range().startInclusive());
            cursor = bucket.range().endExclusive();
        }
        assertEquals(outer.endExclusive(), cursor);
    }

    @Test
    void weekRangeStaysFullButClippedWindowIsOuterIntersection() {
        DateRange outer = new DateRange(LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 9));
        PeriodWindow window = PeriodBuckets.windowWithinOuter(
                ChartGranularity.WEEK, LocalDate.of(2026, 11, 6), outer);
        assertEquals(new DateRange(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 9)),
                window.rawRange());
        assertEquals(outer, window.clippedRange());
        assertEquals(5, window.buckets().getFirst().range().startInclusive().getDayOfMonth());
    }

    @Test
    void dayModeHasOneBucket() {
        PeriodWindow window = PeriodBuckets.windowWithinOuter(ChartGranularity.DAY,
                LocalDate.of(2026, 11, 6), new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)));
        assertEquals(1, window.buckets().size());
        assertTrue(window.buckets().getFirst().range().contains(LocalDate.of(2026, 11, 6)));
    }
}
