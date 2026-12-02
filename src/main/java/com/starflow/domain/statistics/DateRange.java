package com.starflow.domain.statistics;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import com.starflow.domain.DomainValidationException;

/** 左闭右开的日期范围。 */
public record DateRange(LocalDate startInclusive, LocalDate endExclusive) {
    public DateRange {
        Objects.requireNonNull(startInclusive, "startInclusive");
        Objects.requireNonNull(endExclusive, "endExclusive");
        if (!startInclusive.isBefore(endExclusive)) {
            throw new DomainValidationException("endExclusive", "日期范围的结束必须晚于开始。");
        }
    }

    public boolean contains(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return !date.isBefore(startInclusive) && date.isBefore(endExclusive);
    }

    public long dayCount() {
        return ChronoUnit.DAYS.between(startInclusive, endExclusive);
    }

    public DateRange intersect(DateRange other) {
        Objects.requireNonNull(other, "other");
        if (endExclusive.isBefore(other.startInclusive)
                || endExclusive.equals(other.startInclusive)
                || other.endExclusive.isBefore(startInclusive)
                || other.endExclusive.equals(startInclusive)) {
            return null;
        }
        LocalDate start = startInclusive.isAfter(other.startInclusive)
                ? startInclusive : other.startInclusive;
        LocalDate end = endExclusive.isBefore(other.endExclusive)
                ? endExclusive : other.endExclusive;
        return new DateRange(start, end);
    }

    public static DateRange singleDay(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return new DateRange(date, date.plusDays(1));
    }
}
