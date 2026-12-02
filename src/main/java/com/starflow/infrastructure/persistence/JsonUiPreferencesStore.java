package com.starflow.infrastructure.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.starflow.application.preferences.UiPreferences;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

/** 独立 UI 偏好文件，不参与 data.json 快照或 revision。 */
public final class JsonUiPreferencesStore implements UiPreferencesStore {
    private static final JsonMapper JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    private final AppPaths paths;

    public JsonUiPreferencesStore(AppPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths");
    }

    @Override
    public UiPreferences load() {
        Path file = paths.uiPreferencesFile();
        try {
            if (!Files.exists(file)) {
                return UiPreferences.defaults();
            }
            return JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), PreferencesJson.class)
                    .toPreferences();
        } catch (IOException | RuntimeException exception) {
            return UiPreferences.defaults();
        }
    }

    @Override
    public Result<Void> save(UiPreferences preferences) {
        Objects.requireNonNull(preferences, "preferences");
        Path file = paths.uiPreferencesFile();
        Path temp = null;
        try {
            Files.createDirectories(paths.dataDirectory());
            temp = Files.createTempFile(paths.dataDirectory(), "ui-preferences-", ".tmp");
            String json = JSON.writeValueAsString(new PreferencesJson(preferences));
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            PreferencesJson verified = JSON.readValue(Files.readString(temp, StandardCharsets.UTF_8),
                    PreferencesJson.class);
            if (!verified.equals(new PreferencesJson(preferences))) {
                throw new IOException("偏好临时文件回读不一致。");
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED,
                        "文件系统不支持原子替换，UI 偏好未写入。");
            }
            return new Result.Success<>(null);
        } catch (IOException | SecurityException exception) {
            return new Result.Failure<>(ErrorCode.STORAGE_WRITE_FAILED, "保存 UI 偏好失败。",
                    List.of(), null, null, exception);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 残留临时文件不影响正式偏好文件。
                }
            }
        }
    }

    private record PreferencesJson(
            boolean sidebarCollapsed,
            boolean importAiEnabled,
            ViewMode lastViewMode,
            LocalDate lastSelectedDate,
            CalendarMetric lastCalendarMetric,
            List<UUID> lastCategoryIds,
            List<UUID> lastTagIds) {
        private PreferencesJson(UiPreferences preferences) {
            this(preferences.sidebarCollapsed(), preferences.importAiEnabled(),
                    preferences.lastViewMode(), preferences.lastSelectedDate(),
                    preferences.lastCalendarMetric(), preferences.lastCategoryIds(),
                    preferences.lastTagIds());
        }

        private UiPreferences toPreferences() {
            return new UiPreferences(sidebarCollapsed, importAiEnabled, lastViewMode, lastSelectedDate,
                    lastCalendarMetric, lastCategoryIds, lastTagIds);
        }
    }
}
