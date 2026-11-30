package com.starflow.bootstrap;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.Category;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultAppDataFactoryTest {
    @Test
    void createsTenEditableBuiltInCategoriesWithoutBills() {
        AppData data = DefaultAppDataFactory.create(DomainFixtures.CLOCK);
        assertEquals(10, data.categories().size());
        assertTrue(data.categories().stream().allMatch(Category::builtIn));
        assertEquals(6, data.categories().stream().filter(c -> c.scope() == CategoryScope.EXPENSE).count());
        assertEquals(3, data.categories().stream().filter(c -> c.scope() == CategoryScope.INCOME).count());
        assertEquals(1, data.categories().stream().filter(c -> c.scope() == CategoryScope.BOTH).count());
        assertTrue(data.bills().isEmpty());
        assertTrue(data.tags().isEmpty());
        assertTrue(data.importBatches().isEmpty());
    }

    @Test
    void createsDefaultSettingsFromInjectedClock() {
        AppData data = DefaultAppDataFactory.create(DomainFixtures.CLOCK);
        assertEquals(ViewMode.MONTH, data.settings().lastViewMode());
        assertEquals(CalendarMetric.EXPENSE, data.settings().lastCalendarMetric());
        assertEquals(DomainFixtures.NOW.toLocalDate(), data.settings().lastSelectedDate());
        assertEquals(null, data.settings().lastCategoryId());
        assertTrue(data.settings().lastTagIds().isEmpty());
        assertEquals(data.settings().defaultIncomeCategoryId(), data.settings().defaultExpenseCategoryId());
    }

    @Test
    void defaultIdsAreStableAndUnique() {
        AppData first = DefaultAppDataFactory.create(DomainFixtures.CLOCK);
        AppData second = DefaultAppDataFactory.create(DomainFixtures.CLOCK);
        assertEquals(first.categories().stream().map(Category::id).toList(),
                second.categories().stream().map(Category::id).toList());
        assertEquals(first.categories().size(), first.categories().stream().map(Category::id).distinct().count());
    }
}
