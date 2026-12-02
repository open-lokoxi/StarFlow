package com.starflow.bootstrap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.model.AppData;
import com.starflow.infrastructure.persistence.JacksonJsonCodec;
import com.starflow.infrastructure.persistence.JsonFileRepository;

/** A 侧启动恢复编排；诊断期间持有同一 InstanceLock，恢复成功后移交 AppContext。 */
public final class DefaultStartupRecoveryService implements StartupRecoveryService {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Clock clock;
    private AppPaths activePaths;
    private InstanceLock activeLock;
    private StartupDiagnosis lastDiagnosis;
    private AppContext recoveredContext;

    public DefaultStartupRecoveryService(Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public StartupDiagnosis diagnoseAndBoot(AppPaths paths) {
        java.util.Objects.requireNonNull(paths, "paths");
        if (activeLock != null && activeLock.isHeld()) {
            throw new IllegalStateException("已有诊断中的锁，不能重复诊断。");
        }
        ensureDirectory(paths);
        InstanceLock lock = new FileChannelInstanceLock(paths);
        Result<Void> acquired = lock.acquire();
        if (acquired instanceof Result.Failure<Void> failure) {
            if (failure.code() == ErrorCode.INSTANCE_LOCKED) {
                return new StartupDiagnosis.InstanceLocked(paths.lockFile());
            }
            throw new StartupException(failure.code(), failure.message(), failure.technicalCause());
        }
        activePaths = paths;
        activeLock = lock;
        try {
            StartupDiagnosis diagnosis = diagnose(paths);
            lastDiagnosis = diagnosis;
            if (diagnosis instanceof StartupDiagnosis.Ready ready) {
                recoveredContext = ready.context();
                activeLock = ready.context().instanceLock();
            }
            return diagnosis;
        } catch (StartupException exception) {
            StartupDiagnosis diagnosis = switch (exception.code()) {
                case UNSUPPORTED_VERSION -> unsupported(paths);
                default -> new StartupDiagnosis.CorruptedUnrecoverable(
                        exception.getMessage(), paths.dataDirectory());
            };
            lastDiagnosis = diagnosis;
            return diagnosis;
        }
    }

    @Override
    public Result<AppContext> recoverFromBackup(AppPaths paths) {
        if (recoveredContext != null) {
            return new Result.Success<>(recoveredContext);
        }
        if (activeLock == null || !activeLock.isHeld()) {
            return Result.Failure.of(ErrorCode.STORAGE_READ_FAILED, "恢复锁已释放，请重新启动。");
        }
        try {
            JsonFileRepository repository = new JsonFileRepository(paths, new JacksonJsonCodec(), clock);
            if (Files.exists(paths.mainTempFile()) || Files.exists(paths.backupTempFile())) {
                return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED,
                        "存在未清理的账本临时文件，请先在恢复诊断中处理。");
            }
            repository.recoverBackup();
            InstanceLock lock = activeLock;
            AppContext context = createContext(paths, lock);
            activeLock = context.instanceLock();
            recoveredContext = context;
            return new Result.Success<>(context);
        } catch (StorageException exception) {
            return new Result.Failure<>(map(exception), exception.getMessage(),
                    java.util.List.of(), null, null, exception);
        } catch (StartupException exception) {
            return new Result.Failure<>(exception.code(), exception.getMessage(),
                    java.util.List.of(), null, null, exception);
        }
    }

    @Override
    public Result<AppContext> archiveAndInitializeFresh(AppPaths paths) {
        if (activeLock == null || !activeLock.isHeld()) {
            return Result.Failure.of(ErrorCode.STORAGE_READ_FAILED, "恢复锁已释放，请重新启动。");
        }
        try {
            archiveExisting(paths);
            InstanceLock lock = activeLock;
            AppContext context = StarFlowApplication.start(paths, clock, lock);
            activeLock = context.instanceLock();
            recoveredContext = context;
            return new Result.Success<>(context);
        } catch (IOException exception) {
            return new Result.Failure<>(ErrorCode.STORAGE_WRITE_FAILED,
                    "归档现场失败，原文件已保留。", java.util.List.of(), null, null, exception);
        } catch (RuntimeException exception) {
            return new Result.Failure<>(ErrorCode.STORAGE_WRITE_FAILED,
                    "归档现场或新建账本失败，原文件已保留。", java.util.List.of(), null, null, exception);
        }
    }

    @Override
    public void abortAndReleaseLock() {
        if (recoveredContext == null && activeLock != null) {
            activeLock.close();
        }
        activeLock = null;
        activePaths = null;
    }

    public boolean holdsLock() {
        return activeLock != null && activeLock.isHeld();
    }


    public StartupDiagnosis lastDiagnosis() {
        return lastDiagnosis;
    }

    private StartupDiagnosis diagnose(AppPaths paths) {
        if (!Files.exists(paths.dataFile())) {
            if (hasEvidence(paths)) {
                if (Files.exists(paths.backupFile()) && backupValid(paths)) {
                    return backupRecoverable(paths, "主账本缺失，存在有效备份。");
                }
                return new StartupDiagnosis.CorruptedUnrecoverable(
                        "主账本缺失且存在临时文件或恢复证据。", paths.dataDirectory());
            }
            AppContext context = StarFlowApplication.start(paths, clock, activeLock);
            activeLock = null;
            return new StartupDiagnosis.Ready(context);
        }
        try {
            AppContext context = StarFlowApplication.start(paths, clock, activeLock);
            activeLock = null;
            return new StartupDiagnosis.Ready(context);
        } catch (StartupException exception) {
            if (exception.code() == ErrorCode.UNSUPPORTED_VERSION) {
                return unsupported(paths);
            }
            // 首次启动失败时内存候选不会落盘，但备份若存在仍可人工恢复。
            if (Files.exists(paths.backupFile()) && backupValid(paths)) {
                return backupRecoverable(paths, exception.getMessage());
            }
            return new StartupDiagnosis.CorruptedUnrecoverable(exception.getMessage(), paths.dataDirectory());
        } catch (RuntimeException exception) {
            if (Files.exists(paths.backupFile()) && backupValid(paths)) {
                return backupRecoverable(paths, exception.getMessage());
            }
            return new StartupDiagnosis.CorruptedUnrecoverable(exception.getMessage(), paths.dataDirectory());
        }
    }

    private StartupDiagnosis unsupported(AppPaths paths) {
        int found = readVersion(paths.dataFile());
        return new StartupDiagnosis.UnsupportedVersion(found, AppData.CURRENT_SCHEMA_VERSION);
    }

    private StartupDiagnosis backupRecoverable(AppPaths paths, String reason) {
        LocalDateTime savedAt;
        try {
            savedAt = new JsonFileRepository(paths, new JacksonJsonCodec(), clock).backupSavedAt();
        } catch (RuntimeException exception) {
            return new StartupDiagnosis.CorruptedUnrecoverable("备份文件也无法读取。", paths.dataDirectory());
        }
        return new StartupDiagnosis.BackupRecoverable(paths.dataFile(), paths.backupFile(), savedAt, reason);
    }

    private AppContext createContext(AppPaths paths, InstanceLock lock) {
        return StarFlowApplication.start(paths, clock, lock);
    }

    private void archiveExisting(AppPaths paths) throws IOException {
        Path recovery = paths.recoveryDirectory();
        Files.createDirectories(recovery);
        String stamp = LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss"));
        archive(paths.dataFile(), recovery.resolve("data-corrupted-" + stamp + ".json"));
        archive(paths.backupFile(), recovery.resolve("data-backup-" + stamp + ".json"));
        archive(paths.mainTempFile(), recovery.resolve("data-tmp-" + stamp + ".json"));
        archive(paths.backupTempFile(), recovery.resolve("data-bak-tmp-" + stamp + ".json"));
    }

    private static void archive(Path source, Path target) throws IOException {
        if (Files.exists(source)) {
            Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
            Files.delete(source);
        }
    }

    private boolean backupValid(AppPaths paths) {
        try {
            new JsonFileRepository(paths, new JacksonJsonCodec(), clock).backupSavedAt();
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean hasEvidence(AppPaths paths) {
        return Files.exists(paths.backupFile()) || Files.exists(paths.mainTempFile())
                || Files.exists(paths.backupTempFile()) || Files.exists(paths.recoveryDirectory());
    }

    private static int readVersion(Path main) {
        try {
            JsonNode node = JSON.readTree(Files.readString(main, StandardCharsets.UTF_8));
            return node != null && node.has("schemaVersion") ? node.get("schemaVersion").asInt(-1) : -1;
        } catch (IOException | RuntimeException exception) {
            return -1;
        }
    }

    private static void ensureDirectory(AppPaths paths) {
        try {
            Files.createDirectories(paths.dataDirectory());
        } catch (IOException | SecurityException exception) {
            throw new StartupException(ErrorCode.STORAGE_WRITE_FAILED,
                    "无法创建数据目录：" + paths.dataDirectory(), exception);
        }
    }

    private static ErrorCode map(StorageException exception) {
        return switch (exception.failure()) {
            case UNSUPPORTED_VERSION -> ErrorCode.UNSUPPORTED_VERSION;
            case INVALID_DATA -> ErrorCode.STORAGE_READ_FAILED;
            case WRITE_FAILED -> ErrorCode.STORAGE_WRITE_FAILED;
            case READ_FAILED, RECOVERY_NOT_AVAILABLE -> ErrorCode.STORAGE_READ_FAILED;
        };
    }
}
