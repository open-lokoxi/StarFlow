package com.starflow.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

record SettingsJson(
        @JsonProperty(value = "lastViewMode", required = true) ViewMode lastViewMode,
        @JsonProperty(value = "lastSelectedDate", required = true) LocalDate lastSelectedDate,
        @JsonProperty(value = "lastCalendarMetric", required = true) CalendarMetric lastCalendarMetric,
        @JsonProperty(value = "lastCategoryId", required = true) UUID lastCategoryId,
        @JsonProperty(value = "lastTagIds", required = true) List<UUID> lastTagIds,
        @JsonProperty(value = "defaultIncomeCategoryId", required = true) UUID defaultIncomeCategoryId,
        @JsonProperty(value = "defaultExpenseCategoryId", required = true) UUID defaultExpenseCategoryId) {
}
