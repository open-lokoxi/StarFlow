package com.starflow.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.result.Result;
import com.starflow.infrastructure.persistence.JacksonJsonCodec;
import com.starflow.infrastructure.persistence.JsonFileRepository;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultStartupRecoveryServiceTest {
    @TempDir
    Path directory;

    @Test
    void corruptMainWithValidBackupReturnsRecoverableDiagnosisWithoutWriting() throws Exception {
        AppPaths paths = new AppPaths(directory);
        JsonFileRepository repository = new JsonFileRepository(paths,
                new JacksonJsonCodec(), DomainFixtures.CLOCK);
        repository.saveSnapshot(DomainFixtures.appData(DomainFixtures.category(),
                java.util.List.of(), java.util.List.of(), java.util.List.of(),
                DomainFixtures.settings()));
        Files.copy(paths.dataFile(), paths.backupFile(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(paths.dataFile(), "{broken");

        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(DomainFixtures.CLOCK);
        StartupDiagnosis diagnosis = recovery.diagnoseAndBoot(paths);

        assertInstanceOf(StartupDiagnosis.BackupRecoverable.class, diagnosis);
        assertEquals("{broken", Files.readString(paths.dataFile()));
        recovery.abortAndReleaseLock();
    }

    @Test
    void unsupportedVersionIsRefusedWithoutReplacingFiles() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.writeString(paths.dataFile(), "{\"schemaVersion\":999}");

        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(DomainFixtures.CLOCK);
        StartupDiagnosis diagnosis = recovery.diagnoseAndBoot(paths);

        StartupDiagnosis.UnsupportedVersion version = assertInstanceOf(
                StartupDiagnosis.UnsupportedVersion.class, diagnosis);
        assertEquals(999, version.foundVersion());
        assertEquals("{\"schemaVersion\":999}", Files.readString(paths.dataFile()));
        recovery.abortAndReleaseLock();
    }

    @Test
    void bothFilesCorruptReturnUnrecoverableAndKeepEvidence() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(directory);
        Files.writeString(paths.dataFile(), "{main");
        Files.writeString(paths.backupFile(), "{backup");

        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(DomainFixtures.CLOCK);
        StartupDiagnosis diagnosis = recovery.diagnoseAndBoot(paths);

        assertInstanceOf(StartupDiagnosis.CorruptedUnrecoverable.class, diagnosis);
        assertEquals("{main", Files.readString(paths.dataFile()));
        assertEquals("{backup", Files.readString(paths.backupFile()));
        recovery.abortAndReleaseLock();
    }

    @Test
    void restoreArchivesCorruptMainAndMovesLockToContext() throws Exception {
        AppPaths paths = new AppPaths(directory);
        JsonFileRepository repository = new JsonFileRepository(paths,
                new JacksonJsonCodec(), DomainFixtures.CLOCK);
        repository.saveSnapshot(DomainFixtures.appData(DomainFixtures.category(),
                java.util.List.of(), java.util.List.of(), java.util.List.of(),
                DomainFixtures.settings()));
        Files.copy(paths.dataFile(), paths.backupFile(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(paths.dataFile(), "{broken");
        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(DomainFixtures.CLOCK);
        assertInstanceOf(StartupDiagnosis.BackupRecoverable.class, recovery.diagnoseAndBoot(paths));

        Result<AppContext> result = recovery.recoverFromBackup(paths);

        @SuppressWarnings("unchecked")
        Result.Success<AppContext> success = (Result.Success<AppContext>) assertInstanceOf(Result.Success.class, result);
        AppContext context = success.value();
        assertTrue(Files.exists(paths.recoveryDirectory()));
        try (Stream<Path> entries = Files.list(paths.recoveryDirectory())) {
            assertEquals(1, entries.count());
        }
        assertTrue(Files.exists(paths.dataFile()));
        assertEquals(DomainFixtures.NOW.toLocalDate(), context.snapshot().data().settings().lastSelectedDate());
        recovery.abortAndReleaseLock();
        context.instanceLock().close();
    }
}
