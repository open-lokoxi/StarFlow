package com.starflow.bootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Objects;

import com.starflow.application.bill.DefaultBillService;
import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.entry.DefaultEntryService;
import com.starflow.application.importing.AiCategoryAdvisor;
import com.starflow.application.importing.ImportService;
import com.starflow.application.importing.DefaultImportCommitService;
import com.starflow.application.importing.UnavailableAiCategoryAdvisor;
import com.starflow.application.metadata.DefaultMetadataService;
import com.starflow.application.metadata.DefaultMetadataUsageService;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.query.QueryService;
import com.starflow.application.query.DefaultQueryService;
import com.starflow.application.statistics.DefaultStatisticsService;
import com.starflow.application.statistics.StatisticsService;
import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.infrastructure.persistence.JacksonJsonCodec;
import com.starflow.infrastructure.persistence.JsonFileRepository;
import com.starflow.infrastructure.persistence.JsonUiPreferencesStore;
import com.starflow.infrastructure.importer.CsvImportService;

public final class StarFlowApplication {
    private StarFlowApplication() {
    }

    public static AppContext start(AppPaths paths, Clock clock) {
        return start(paths, clock, new FileChannelInstanceLock(paths));
    }

    static AppContext start(AppPaths paths, Clock clock, InstanceLock instanceLock) {
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(clock, "clock");
        ensureDataDirectory(paths);
        if (instanceLock != null) {
            var acquired = instanceLock.acquire();
            if (acquired instanceof com.starflow.application.result.Result.Failure<Void> failure) {
                throw new StartupException(failure.code(), failure.message(), failure.technicalCause());
            }
        }

        JsonFileRepository repository = new JsonFileRepository(paths, new JacksonJsonCodec(), clock);
        AppData data = loadOrInitialize(paths, repository, clock);
        AppSnapshot snapshot;
        try {
            snapshot = new AppSnapshot(0, data, clock);
        } catch (RuntimeException exception) {
            throw new StartupException(ErrorCode.STORAGE_READ_FAILED,
                    "账本内容校验失败，已停止启动。", exception);
        }
        SnapshotStore store = new SnapshotStore(snapshot);
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock, List.of());
        DefaultBillService billService = new DefaultBillService(store, coordinator, clock);
        DefaultMetadataService metadataService = new DefaultMetadataService(coordinator, clock);
        DefaultMetadataUsageService usageService = new DefaultMetadataUsageService(store);
        DefaultEntryService entryService = new DefaultEntryService(billService);
        BackgroundTaskExecutor backgroundTaskExecutor = new DefaultBackgroundTaskExecutor();
        UiPreferencesStore uiPreferencesStore = new JsonUiPreferencesStore(paths);
        QueryService queryService = new DefaultQueryService();
        StatisticsService statisticsService = new DefaultStatisticsService(queryService);
        ImportService importCommitService = new DefaultImportCommitService(coordinator, clock);
        AiCategoryAdvisor aiCategoryAdvisor = new UnavailableAiCategoryAdvisor();
        ImportService importService = new CsvImportService(importCommitService, clock, aiCategoryAdvisor);
        return new AppContext(snapshot, clock, paths, store, coordinator, billService,
                metadataService, usageService, entryService, backgroundTaskExecutor,
                uiPreferencesStore, queryService, statisticsService, importService, aiCategoryAdvisor,
                instanceLock);
    }

    private static void ensureDataDirectory(AppPaths paths) {
        try {
            Files.createDirectories(paths.dataDirectory());
        } catch (IOException | SecurityException exception) {
            throw new StartupException(ErrorCode.STORAGE_WRITE_FAILED,
                    "无法创建数据目录：" + paths.dataDirectory(), exception);
        }
    }

    private static AppData loadOrInitialize(AppPaths paths, JsonFileRepository repository, Clock clock) {
        boolean mainExists = pathExists(paths.dataFile());
        if (!mainExists) {
            if (pathExists(paths.backupFile()) || pathExists(paths.mainTempFile())
                    || pathExists(paths.backupTempFile()) || pathExists(paths.recoveryDirectory())) {
                throw new StartupException(ErrorCode.STORAGE_READ_FAILED,
                        "主账本缺失且存在备份、临时文件或恢复证据，已停止初始化以保护数据。");
            }
            AppData initial = DefaultAppDataFactory.create(clock);
            try {
                DataRepository.SaveResult saved = repository.saveSnapshot(initial);
                if (!saved.committed()) {
                    throw new StartupException(ErrorCode.STORAGE_WRITE_FAILED,
                            "首次初始化账本失败。");
                }
            } catch (StorageException exception) {
                throw new StartupException(ErrorCode.STORAGE_WRITE_FAILED,
                        "首次初始化账本失败。", exception);
            }
            return initial;
        }

        try {
            DataRepository.LoadResult result = repository.load();
            if (result.data() == null) {
                throw new StartupException(ErrorCode.STORAGE_READ_FAILED,
                        "账本主文件不存在，已停止启动。");
            }
            return result.data();
        } catch (StorageException exception) {
            throw new StartupException(mapStorageCode(exception), exception.getMessage(), exception);
        }
    }

    private static boolean pathExists(Path path) {
        try {
            boolean exists = Files.exists(path);
            if (!exists && !Files.notExists(path)) {
                throw new StartupException(ErrorCode.STORAGE_READ_FAILED,
                        "无法确认账本文件状态，已停止启动。");
            }
            return exists;
        } catch (SecurityException exception) {
            throw new StartupException(ErrorCode.STORAGE_READ_FAILED,
                    "无法访问账本目录，已停止启动。", exception);
        }
    }

    private static ErrorCode mapStorageCode(StorageException exception) {
        return switch (exception.failure()) {
            case UNSUPPORTED_VERSION -> ErrorCode.UNSUPPORTED_VERSION;
            case INVALID_DATA -> ErrorCode.STORAGE_READ_FAILED;
            case WRITE_FAILED -> ErrorCode.STORAGE_WRITE_FAILED;
            case READ_FAILED, RECOVERY_NOT_AVAILABLE -> ErrorCode.STORAGE_READ_FAILED;
        };
    }
}
