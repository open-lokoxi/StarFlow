package com.starflow.application.preferences;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

public record UiPreferences(
        boolean sidebarCollapsed,
        boolean importAiEnabled,
        ViewMode lastViewMode,
        LocalDate lastSelectedDate,
        CalendarMetric lastCalendarMetric,
        List<UUID> lastCategoryIds,
        List<UUID> lastTagIds) {
    public UiPreferences {
        lastCalendarMetric = lastCalendarMetric == null ? CalendarMetric.TOTAL : lastCalendarMetric;
        lastCategoryIds = lastCategoryIds == null ? List.of() : List.copyOf(lastCategoryIds);
        lastTagIds = lastTagIds == null ? List.of() : List.copyOf(lastTagIds);
    }

    public static UiPreferences defaults() {
        return new UiPreferences(false, false, null, null, CalendarMetric.TOTAL, List.of(), List.of());
    }
}
