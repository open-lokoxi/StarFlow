package com.starflow.application.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.starflow.application.query.BillQuery;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

class StatisticsContextTest {

    private static final LocalDate ANCHOR = LocalDate.of(2026, 11, 18);

    @Test
    void defaultsUseMonthExpenseAndNoSelection() {
        StatisticsContext context = StatisticsContext.defaults(ANCHOR);

        assertEquals(ViewMode.MONTH, context.mode());
        assertEquals(ANCHOR, context.anchorDate());
        assertEquals(CalendarMetric.EXPENSE, context.metric());
        assertEquals(BillQuery.none(), context.query());
        assertInstanceOf(SelectionState.None.class, context.selection());
    }

    @Test
    void nullSelectionFallsBackToNone() {
        StatisticsContext context = new StatisticsContext(ViewMode.WEEK, ANCHOR,
                CalendarMetric.INCOME, BillQuery.none(), null);

        assertInstanceOf(SelectionState.None.class, context.selection());
    }

    @Test
    void rejectsNullRequiredFields() {
        assertThrows(NullPointerException.class, () -> new StatisticsContext(null, ANCHOR,
                CalendarMetric.EXPENSE, BillQuery.none(), SelectionState.none()));
        assertThrows(NullPointerException.class, () -> new StatisticsContext(ViewMode.MONTH, null,
                CalendarMetric.EXPENSE, BillQuery.none(), SelectionState.none()));
        assertThrows(NullPointerException.class, () -> new StatisticsContext(ViewMode.MONTH, ANCHOR,
                null, BillQuery.none(), SelectionState.none()));
        assertThrows(NullPointerException.class, () -> new StatisticsContext(ViewMode.MONTH, ANCHOR,
                CalendarMetric.EXPENSE, null, SelectionState.none()));
    }
}
