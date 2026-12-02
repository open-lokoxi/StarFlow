package com.starflow.application.preferences;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiPreferencesTest {
    @Test
    void defaultsUseTotalAndNoFilters() {
        UiPreferences preferences = UiPreferences.defaults();
        assertEquals(com.starflow.domain.enums.CalendarMetric.TOTAL, preferences.lastCalendarMetric());
        assertTrue(preferences.lastCategoryIds().isEmpty());
        assertTrue(preferences.lastTagIds().isEmpty());
    }
}
