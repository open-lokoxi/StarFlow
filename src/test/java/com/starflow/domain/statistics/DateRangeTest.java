package com.starflow.domain.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;

class DateRangeTest {

    @Test
    void containsStartInclusivelyAndExcludesEnd() {
        DateRange range = new DateRange(LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 19));

        assertTrue(range.contains(LocalDate.of(2026, 11, 18)));
        assertFalse(range.contains(LocalDate.of(2026, 11, 19)));
        assertFalse(range.contains(LocalDate.of(2026, 11, 17)));
    }

    @Test
    void countsLeapYearFebruaryAsTwentyNineDays() {
        DateRange february = new DateRange(LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1));

        assertEquals(29, february.dayCount());
    }

    @Test
    void coversWholeLeapYearIncludingFebruaryTwentyNinth() {
        DateRange year = new DateRange(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1));

        assertEquals(366, year.dayCount());
        assertTrue(year.contains(LocalDate.of(2024, 2, 29)));
    }

    @Test
    void rejectsRangeWhoseEndIsNotAfterStart() {
        assertThrows(DomainValidationException.class,
                () -> new DateRange(LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 18)));
        assertThrows(DomainValidationException.class,
                () -> new DateRange(LocalDate.of(2026, 11, 19), LocalDate.of(2026, 11, 18)));
    }

    @Test
    void rejectsNullBoundariesAndNullDate() {
        assertThrows(NullPointerException.class,
                () -> new DateRange(null, LocalDate.of(2026, 11, 19)));
        assertThrows(NullPointerException.class,
                () -> new DateRange(LocalDate.of(2026, 11, 18), null));

        DateRange range = new DateRange(LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 19));
        assertThrows(NullPointerException.class, () -> range.contains(null));
    }
}
