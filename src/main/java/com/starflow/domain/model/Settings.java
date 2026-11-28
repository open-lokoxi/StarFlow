package com.starflow.domain.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.validation.DomainChecks;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record Settings(
        ViewMode lastViewMode,
        LocalDate lastSelectedDate,
        CalendarMetric lastCalendarMetric,
        UUID lastCategoryId,
        List<UUID> lastTagIds,
        UUID defaultIncomeCategoryId,
        UUID defaultExpenseCategoryId) {

    public Settings {
        requireNonNull(lastViewMode, "lastViewMode");
        requireNonNull(lastSelectedDate, "lastSelectedDate");
        requireNonNull(lastCalendarMetric, "lastCalendarMetric");
        requireNonNull(defaultIncomeCategoryId, "defaultIncomeCategoryId");
        requireNonNull(defaultExpenseCategoryId, "defaultExpenseCategoryId");
        if (lastTagIds == null) {
            throw new DomainValidationException("lastTagIds", "lastTagIds 不能为空。");
        }
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID tagId : lastTagIds) {
            if (tagId == null) {
                throw new DomainValidationException("lastTagIds", "lastTagIds 不能包含 null。");
            }
            if (!unique.add(tagId)) {
                throw new DomainValidationException("lastTagIds", "lastTagIds 不能包含重复 ID。");
            }
        }
        lastTagIds = List.copyOf(unique);
    }

    public static Settings defaults(LocalDate today, UUID defaultCategoryId) {
        requireNonNull(today, "today");
        requireNonNull(defaultCategoryId, "defaultCategoryId");
        return new Settings(ViewMode.MONTH, today, CalendarMetric.EXPENSE, null, List.of(),
                defaultCategoryId, defaultCategoryId);
    }

    @Override
    public List<UUID> lastTagIds() {
        return Collections.unmodifiableList(lastTagIds);
    }
}
