package com.starflow.infrastructure.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.model.AppData;
import com.starflow.infrastructure.persistence.JacksonJsonCodec;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonFileRepositoryTest {
    @TempDir
    Path directory;

    private final JacksonJsonCodec codec = new JacksonJsonCodec();
    private AppPaths paths;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        paths = new AppPaths(directory);
    }

    @Test
    void savesMainAndKeepsPreviousMainAsBackup() throws IOException {
        JsonFileRepository repository = repository();
        AppData first = data();
        AppData second = data();

        assertTrue(repository.saveSnapshot(first).committed());
        assertTrue(repository.saveSnapshot(second).committed());

        assertEquals(second, codec.deserialize(Files.readString(paths.dataFile(), StandardCharsets.UTF_8)));
        assertEquals(first, codec.deserialize(Files.readString(paths.backupFile(), StandardCharsets.UTF_8)));
        assertFalse(Files.exists(directory.resolve("data.json.tmp")));
        assertFalse(Files.exists(directory.resolve("data.json.bak.tmp")));
    }

    @Test
    void firstSaveCreatesMainWithoutRequiringBackup() throws IOException {
        JsonFileRepository repository = repository();
        AppData data = data();

        assertTrue(repository.saveSnapshot(data).committed());
        assertEquals(data, codec.deserialize(Files.readString(paths.dataFile(), StandardCharsets.UTF_8)));
        assertFalse(Files.exists(paths.backupFile()));
    }

    @Test
    void leavesOldFilesUntouchedWhenTemporaryWriteFails() throws IOException {
        JsonFileRepository initial = repository();
        AppData first = data();
        initial.saveSnapshot(first);
        String oldMain = Files.readString(paths.dataFile(), StandardCharsets.UTF_8);
        String oldBackup = Files.exists(paths.backupFile())
                ? Files.readString(paths.backupFile(), StandardCharsets.UTF_8) : null;

        FailingFileOperations files = new FailingFileOperations();
        files.failStage = Stage.TEMP_WRITE;
        JsonFileRepository failing = new JsonFileRepository(paths, codec, DomainFixtures.CLOCK, files);

        StorageException exception = assertThrows(StorageException.class,
                () -> failing.saveSnapshot(data()));

        assertEquals(StorageException.StorageFailure.WRITE_FAILED, exception.failure());
        assertEquals(oldMain, Files.readString(paths.dataFile(), StandardCharsets.UTF_8));
        assertEquals(oldBackup, oldBackup == null ? null
                : Files.readString(paths.backupFile(), StandardCharsets.UTF_8));
    }

    @Test
    void leavesMainUnchangedWhenBackupReplacementFails() throws IOException {
        JsonFileRepository initial = repository();
        AppData first = data();
        initial.saveSnapshot(first);
        initial.saveSnapshot(data());
        String oldMain = Files.readString(paths.dataFile(), StandardCharsets.UTF_8);
        String oldBackup = Files.readString(paths.backupFile(), StandardCharsets.UTF_8);

        FailingFileOperations files = new FailingFileOperations();
        files.failStage = Stage.BACKUP_ATOMIC_MOVE;
        JsonFileRepository failing = new JsonFileRepository(paths, codec, DomainFixtures.CLOCK, files);

        StorageException exception = assertThrows(StorageException.class,
                () -> failing.saveSnapshot(data()));

        assertEquals(StorageException.StorageFailure.WRITE_FAILED, exception.failure());
        assertEquals(oldMain, Files.readString(paths.dataFile(), StandardCharsets.UTF_8));
        assertEquals(oldBackup, Files.readString(paths.backupFile(), StandardCharsets.UTF_8));
    }

    @Test
    void rejectsCorruptMainAndOnlyRecoversWhenExplicitlyRequested() throws IOException {
        JsonFileRepository repository = repository();
        AppData backupData = data();
        repository.saveSnapshot(backupData);
        repository.saveSnapshot(data());
        Files.writeString(paths.dataFile(), "{broken", StandardCharsets.UTF_8);

        StorageException loadFailure = assertThrows(StorageException.class, repository::load);
        assertEquals(StorageException.StorageFailure.INVALID_DATA, loadFailure.failure());
        assertTrue(loadFailure.recoveryAvailable());
        assertEquals("{broken", Files.readString(paths.dataFile(), StandardCharsets.UTF_8));

        DataRepository.LoadResult recovered = repository.recoverBackup();

        assertEquals(DataRepository.LoadResult.Source.BACKUP, recovered.source());
        assertEquals(backupData, recovered.data());
        assertEquals(backupData, codec.deserialize(Files.readString(paths.dataFile(), StandardCharsets.UTF_8)));
        try (var files = Files.list(directory.resolve("recovery"))) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void reportsUnsupportedVersionWithoutOfferingBackupRecovery() throws IOException {
        JsonFileRepository repository = repository();
        repository.saveSnapshot(data());
        String current = Files.readString(paths.dataFile(), StandardCharsets.UTF_8);
        Files.writeString(paths.dataFile(), current.replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
                StandardCharsets.UTF_8);

        StorageException exception = assertThrows(StorageException.class, repository::load);

        assertEquals(StorageException.StorageFailure.UNSUPPORTED_VERSION, exception.failure());
        assertFalse(exception.recoveryAvailable());
    }

    @Test
    void missingOrInvalidBackupCannotBeRecovered() throws IOException {
        JsonFileRepository repository = repository();
        StorageException missing = assertThrows(StorageException.class, repository::recoverBackup);
        assertEquals(StorageException.StorageFailure.RECOVERY_NOT_AVAILABLE, missing.failure());

        Files.createDirectories(directory);
        Files.writeString(paths.backupFile(), "{broken", StandardCharsets.UTF_8);
        StorageException invalid = assertThrows(StorageException.class, repository::recoverBackup);
        assertEquals(StorageException.StorageFailure.INVALID_DATA, invalid.failure());
        assertEquals("{broken", Files.readString(paths.backupFile(), StandardCharsets.UTF_8));
    }

    @Test
    void reportsReadFailureSeparatelyFromInvalidContent() throws IOException {
        JsonFileRepository repository = repository();
        repository.saveSnapshot(data());
        FailingFileOperations files = new FailingFileOperations();
        files.failStage = Stage.READ;
        JsonFileRepository failing = new JsonFileRepository(paths, codec, DomainFixtures.CLOCK, files);
        StorageException exception = assertThrows(StorageException.class, failing::load);
        assertEquals(StorageException.StorageFailure.READ_FAILED, exception.failure());
    }

    @Test
    void loadReturnsMissingWhenMainDoesNotExist() {
        JsonFileRepository repository = repository();
        assertEquals(DataRepository.LoadResult.Source.MISSING, repository.load().source());
    }

    private JsonFileRepository repository() {
        return new JsonFileRepository(paths, codec, DomainFixtures.CLOCK);
    }

    private static AppData data() {
        return DomainFixtures.appData(DomainFixtures.category(), List.of(), List.of(),
                List.of(), DomainFixtures.settings());
    }

    private enum Stage {
        NONE,
        TEMP_WRITE,
        BACKUP_ATOMIC_MOVE,
        READ
    }

    private static final class FailingFileOperations implements JsonFileRepository.FileOperations {
        private Stage failStage = Stage.NONE;

        @Override
        public boolean exists(Path path) {
            return Files.exists(path);
        }

        @Override
        public String readString(Path path) throws IOException {
            if (failStage == Stage.READ) {
                throw new IOException("injected read failure");
            }
            return Files.readString(path, StandardCharsets.UTF_8);
        }

        @Override
        public void writeString(Path path, String content) throws IOException {
            if (failStage == Stage.TEMP_WRITE && path.getFileName().toString().endsWith(".tmp")) {
                throw new IOException("injected temp write failure");
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
        }

        @Override
        public void copy(Path source, Path target) throws IOException {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }

        @Override
        public void atomicMove(Path source, Path target) throws IOException {
            if (failStage == Stage.BACKUP_ATOMIC_MOVE
                    && target.getFileName().toString().equals("data.json.bak")) {
                throw new IOException("injected backup move failure");
            }
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        }

        @Override
        public void delete(Path path) throws IOException {
            Files.delete(path);
        }

        @Override
        public void createDirectories(Path path) throws IOException {
            Files.createDirectories(path);
        }
    }
}