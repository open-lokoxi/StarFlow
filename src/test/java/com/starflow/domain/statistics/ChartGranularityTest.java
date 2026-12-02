package com.starflow.domain.statistics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChartGranularityTest {
    @Test
    void derivesAutomaticGranularityFromSpan() {
        assertEquals(ChartGranularity.DAY, ChartGranularity.autoForSpanDays(1));
        assertEquals(ChartGranularity.WEEK, ChartGranularity.autoForSpanDays(2));
        assertEquals(ChartGranularity.WEEK, ChartGranularity.autoForSpanDays(31));
        assertEquals(ChartGranularity.MONTH, ChartGranularity.autoForSpanDays(32));
        assertEquals(ChartGranularity.MONTH, ChartGranularity.autoForSpanDays(365));
        assertEquals(ChartGranularity.YEAR, ChartGranularity.autoForSpanDays(366));
    }
}
