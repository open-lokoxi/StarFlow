package com.starflow.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SettingsTest {
    @Test
    void defensivelyCopiesTagIdsAndRejectsDuplicates() {
        List<UUID> ids = new ArrayList<>();
        ids.add(UUID.randomUUID());
        Settings settings = new Settings(com.starflow.domain.enums.ViewMode.MONTH,
                DomainFixtures.NOW.toLocalDate(), com.starflow.domain.enums.CalendarMetric.EXPENSE,
                null, ids, DomainFixtures.defaultCategory().id(),
                DomainFixtures.defaultCategory().id());
        ids.add(UUID.randomUUID());
        assertEquals(1, settings.lastTagIds().size());
        assertThrows(UnsupportedOperationException.class, () -> settings.lastTagIds().add(UUID.randomUUID()));
        UUID duplicate = UUID.randomUUID();
        assertThrows(DomainValidationException.class, () -> new Settings(
                com.starflow.domain.enums.ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(),
                com.starflow.domain.enums.CalendarMetric.EXPENSE, null, List.of(duplicate, duplicate),
                DomainFixtures.defaultCategory().id(), DomainFixtures.defaultCategory().id()));
    }
}
