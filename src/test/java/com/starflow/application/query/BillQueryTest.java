package com.starflow.application.query;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillQueryTest {
    @Test
    void collapsesBothTypesToUnfiltered() {
        BillQuery query = new BillQuery(Set.of(BillType.INCOME, BillType.EXPENSE),
                Set.of(), Set.of(), "  ", null);
        assertTrue(query.types().isEmpty());
        assertTrue(query.isUnfiltered());
        assertEquals(com.starflow.domain.enums.CalendarMetric.TOTAL,
                query.derivedCalendarMetric());
    }

    @Test
    void withoutTypesKeepsOtherFilters() {
        BillQuery query = new BillQuery(Set.of(BillType.EXPENSE), Set.of(), Set.of(),
                " coffee ", null);
        BillQuery summary = query.withoutTypes();
        assertTrue(summary.types().isEmpty());
        assertEquals("coffee", summary.keyword());
    }
}
