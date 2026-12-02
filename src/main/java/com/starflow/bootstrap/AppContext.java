package com.starflow.bootstrap;

import java.time.Clock;
import java.util.Objects;

import com.starflow.application.bill.BillService;
import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.importing.AiCategoryAdvisor;
import com.starflow.application.importing.ImportService;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.query.QueryService;
import com.starflow.application.statistics.StatisticsService;
import com.starflow.domain.model.AppSnapshot;

public record AppContext(
        AppSnapshot snapshot,
        Clock clock,
        AppPaths paths,
        SnapshotStore snapshotStore,
        CommitCoordinator commitCoordinator,
        BillService billService,
        MetadataService metadataService,
        MetadataUsageService metadataUsageService,
        EntryService entryService,
        BackgroundTaskExecutor backgroundTaskExecutor,
        UiPreferencesStore uiPreferencesStore,
        QueryService queryService,
        StatisticsService statisticsService,
        ImportService importService,
        AiCategoryAdvisor aiCategoryAdvisor,
        InstanceLock instanceLock) {

    public AppContext {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(snapshotStore, "snapshotStore");
        Objects.requireNonNull(commitCoordinator, "commitCoordinator");
        Objects.requireNonNull(billService, "billService");
        Objects.requireNonNull(metadataService, "metadataService");
        Objects.requireNonNull(metadataUsageService, "metadataUsageService");
        Objects.requireNonNull(entryService, "entryService");
        Objects.requireNonNull(backgroundTaskExecutor, "backgroundTaskExecutor");
        Objects.requireNonNull(uiPreferencesStore, "uiPreferencesStore");
        Objects.requireNonNull(queryService, "queryService");
        Objects.requireNonNull(statisticsService, "statisticsService");
        Objects.requireNonNull(importService, "importService");
        Objects.requireNonNull(aiCategoryAdvisor, "aiCategoryAdvisor");
    }
}