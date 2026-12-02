package com.starflow.infrastructure.persistence;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.preferences.UiPreferences;
import com.starflow.application.result.Result;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonUiPreferencesStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void missingAndCorruptFilesFallBackToDefaults() throws Exception {
        JsonUiPreferencesStore store = new JsonUiPreferencesStore(new AppPaths(tempDir));
        assertEquals(UiPreferences.defaults(), store.load());

        Files.writeString(tempDir.resolve("ui-preferences.json"), "{broken", StandardCharsets.UTF_8);
        assertEquals(UiPreferences.defaults(), store.load());
    }

    @Test
    void savesAndLoadsWithoutTouchingLedgerRevision() throws Exception {
        JsonUiPreferencesStore store = new JsonUiPreferencesStore(new AppPaths(tempDir));
        UiPreferences preferences = new UiPreferences(true, true, ViewMode.WEEK,
                LocalDate.of(2026, 12, 1), CalendarMetric.EXPENSE, List.of(), List.of());

        Result<Void> saved = store.save(preferences);

        assertInstanceOf(Result.Success.class, saved);
        assertEquals(preferences, store.load());
        assertTrue(Files.exists(tempDir.resolve("ui-preferences.json")));
        assertTrue(Files.notExists(tempDir.resolve("data.json")));
    }
}
