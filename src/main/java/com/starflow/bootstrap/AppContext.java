package com.starflow.bootstrap;

import java.time.Clock;
import java.util.Objects;

import com.starflow.application.bill.BillService;
import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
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
        EntryService entryService) {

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
    }
}
