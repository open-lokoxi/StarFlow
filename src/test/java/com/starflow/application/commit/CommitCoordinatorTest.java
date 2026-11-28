package com.starflow.application.commit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Settings;
import com.starflow.infrastructure.persistence.JacksonJsonCodec;
import com.starflow.infrastructure.persistence.JsonFileRepository;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommitCoordinatorTest {
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Clock clock = DomainFixtures.fixedClockAt(
            LocalDateTime.of(2026, 11, 19, 12, 34, 56, 789_000_000));
    private Path temporaryDirectory;

    @AfterEach
    void cleanUp() throws IOException {
        executor.shutdownNow();
        if (temporaryDirectory != null && Files.exists(temporaryDirectory)) {
            try (var paths = Files.walk(temporaryDirectory)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException exception) {
                        throw new UncheckedIOException(exception);
                    }
                });
            }
        }
    }

    @Test
    void savesBeforeInstallingAndIncrementsRevisionByOne() {
        AppData initialData = data(List.of());
        AppSnapshot initial = new AppSnapshot(4, initialData, clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        List<DataChanged> events = new ArrayList<>();
        CommitCoordinator coordinator = coordinator(store, repository, events::add);

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Success<CommitSuccess> success = success(result);
        CommitSuccess value = success.value();
        assertEquals(4, value.previousRevision());
        assertEquals(5, value.newRevision());
        assertEquals(1, repository.saveCalls);
        assertEquals(5, store.current().revision());
        assertSame(store.current(), value.snapshot());
        assertEquals(LocalDateTime.of(2026, 11, 19, 12, 34, 56),
                repository.lastSaved.savedAt());
        assertEquals(1, events.size());
        assertEquals(4, events.get(0).previousRevision());
        assertEquals(5, events.get(0).newRevision());
    }

    @Test
    void failedSaveLeavesOldReferenceDataAndRevisionUnchanged() {
        AppSnapshot initial = new AppSnapshot(2, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        repository.failure = new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                "injected save failure");
        SnapshotStore store = new SnapshotStore(initial);
        List<DataChanged> events = new ArrayList<>();
        CommitCoordinator coordinator = coordinator(store, repository, events::add);

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Failure<CommitSuccess> failure = failure(result);
        assertEquals(ErrorCode.STORAGE_WRITE_FAILED, failure.code());
        assertNotNull(failure.technicalCause());
        assertSame(initial, store.current());
        assertEquals(initial.data(), store.current().data());
        assertEquals(2, store.current().revision());
        assertTrue(events.isEmpty());
    }

    @Test
    void repeatedCommitDuringSaveReturnsBusyWithoutSecondWrite() throws Exception {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        BlockingRepository repository = new BlockingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Future<Result<CommitSuccess>> first = executor.submit(
                () -> coordinator.commit(snapshot -> data(List.of(bill()))));
        assertTrue(repository.saveEntered.await(5, TimeUnit.SECONDS));
        Result<CommitSuccess> second = coordinator.commit(snapshot -> {
            throw new AssertionError("busy commit must not build a candidate");
        });
        repository.allowSave.countDown();

        Result.Success<CommitSuccess> firstSuccess = success(
                first.get(5, TimeUnit.SECONDS));
        Result.Failure<CommitSuccess> busy = failure(second);
        assertEquals(ErrorCode.BUSY, busy.code());
        assertEquals(1, repository.saveCalls);
        assertEquals(1, firstSuccess.value().newRevision());
    }

    @Test
    void listenerFailureDoesNotStopLaterListeners() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        List<Integer> calls = new ArrayList<>();
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock, List.of(
                event -> {
                    calls.add(1);
                    throw new IllegalStateException("first listener failed");
                },
                event -> calls.add(2)));

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Success<CommitSuccess> success = success(result);
        assertEquals(List.of(1, 2), calls);
        assertEquals(1, success.value().notificationFailures().size());
        assertEquals(0, success.value().notificationFailures().get(0).listenerIndex());
    }

    @Test
    void checkedListenerFailureIsReportedWithoutChangingCommitSuccess() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        Exception listenerError = new IOException("checked listener failure");
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock,
                List.of(event -> {
                    throw listenerError;
                }));

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Success<CommitSuccess> success = success(result);
        assertEquals(1, success.value().newRevision());
        assertSame(listenerError, success.value().notificationFailures().get(0).cause());
    }

    @Test
    void realJsonRepositoryPersistsCoordinatorCommitInTemporaryDirectory() throws IOException {
        temporaryDirectory = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "dev05-commit-");
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        SnapshotStore store = new SnapshotStore(initial);
        JsonFileRepository repository = new JsonFileRepository(new AppPaths(temporaryDirectory),
                new JacksonJsonCodec(), clock);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });
        Bill committedBill = bill();

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(committedBill)));

        success(result);
        assertEquals(1, store.current().revision());
        AppData loaded = repository.load().data();
        assertEquals(List.of(committedBill), loaded.bills());
        assertEquals(store.current().data(), loaded);
    }

    @Test
    void nullCandidateIsValidationFailureWithoutRepositoryCall() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Result<CommitSuccess> result = coordinator.commit(snapshot -> null);

        Result.Failure<CommitSuccess> failure = failure(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals(0, repository.saveCalls);
        assertSame(initial, store.current());
    }

    @Test
    void invalidDataFromRepositoryIsReportedAsValidation() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        repository.failure = new StorageException(StorageException.StorageFailure.INVALID_DATA,
                "injected invalid candidate");
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Failure<CommitSuccess> failure = failure(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertNotNull(failure.technicalCause());
        assertSame(initial, store.current());
    }

    @Test
    void invalidCandidateDoesNotCallRepository() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Bill dangling = DomainFixtures.bill(UUID.randomUUID(), UUID.randomUUID(),
                LocalDateTime.of(2026, 11, 18, 12, 0));
        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(dangling)));

        Result.Failure<CommitSuccess> failure = failure(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals(0, repository.saveCalls);
        assertSame(initial, store.current());
    }

    @Test
    void successfulCommitPublishesExactlyOneDataChanged() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        List<DataChanged> events = new ArrayList<>();
        CommitCoordinator coordinator = coordinator(store, repository, events::add);

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        success(result);
        assertEquals(1, events.size());
    }

    @Test
    void supportsRuntimeListenerRegistrationAndUnregistration() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        List<DataChanged> events = new ArrayList<>();
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock, List.of());
        DataChangedListener listener = events::add;

        assertTrue(coordinator.addListener(listener));
        assertFalse(coordinator.addListener(listener));
        success(coordinator.commit(snapshot -> data(List.of(bill()))));
        assertEquals(1, events.size());

        assertTrue(coordinator.removeListener(listener));
        assertFalse(coordinator.removeListener(listener));
        success(coordinator.commit(snapshot -> data(List.of())));
        assertEquals(1, events.size());
        assertThrows(NullPointerException.class, () -> coordinator.addListener(null));
        assertThrows(NullPointerException.class, () -> coordinator.removeListener(null));
    }

    @Test
    void listenerAddedDuringNotificationStartsWithNextCommit() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock, List.of());
        List<DataChanged> lateEvents = new ArrayList<>();
        DataChangedListener lateListener = lateEvents::add;
        coordinator.addListener(event -> coordinator.addListener(lateListener));

        success(coordinator.commit(snapshot -> data(List.of(bill()))));
        assertTrue(lateEvents.isEmpty());

        success(coordinator.commit(snapshot -> data(List.of())));
        assertEquals(1, lateEvents.size());
    }

    @Test
    void listenerFailureDoesNotTurnCommittedSaveIntoFailure() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        RuntimeException listenerError = new IllegalStateException("listener failed");
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, clock,
                List.of(event -> {
                    throw listenerError;
                }));

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Success<CommitSuccess> success = success(result);
        assertEquals(1, success.value().newRevision());
        assertEquals(1, success.value().notificationFailures().size());
        assertSame(listenerError, success.value().notificationFailures().get(0).cause());
        assertEquals(1, repository.saveCalls);
        assertEquals(1, store.current().revision());
    }

    @Test
    void settingsCommitReplaysAgainstLatestSnapshotWithoutLosingBill() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Bill committedBill = bill();
        Result<CommitSuccess> billResult = coordinator.commit(snapshot -> data(List.of(committedBill)));
        success(billResult);

        Result<CommitSuccess> settingsResult = coordinator.commitSettings(settings ->
                new Settings(ViewMode.YEAR, settings.lastSelectedDate(), CalendarMetric.INCOME,
                        settings.lastCategoryId(), settings.lastTagIds(),
                        settings.defaultIncomeCategoryId(), settings.defaultExpenseCategoryId()));

        Result.Success<CommitSuccess> success = success(settingsResult);
        assertEquals(2, success.value().newRevision());
        assertEquals(List.of(committedBill), success.value().snapshot().data().bills());
        assertEquals(ViewMode.YEAR, success.value().snapshot().data().settings().lastViewMode());
        assertEquals(2, repository.saveCalls);
    }

    @Test
    void readDuringSaveStillReturnsPreviouslyCommittedSnapshot() throws Exception {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        BlockingRepository repository = new BlockingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Future<Result<CommitSuccess>> commit = executor.submit(
                () -> coordinator.commit(snapshot -> data(List.of(bill()))));
        assertTrue(repository.saveEntered.await(5, TimeUnit.SECONDS));
        assertSame(initial, store.current());
        assertEquals(0, store.current().revision());
        repository.allowSave.countDown();

        success(commit.get(5, TimeUnit.SECONDS));
        assertEquals(1, store.current().revision());
    }

    @Test
    void snapshotStoreRejectsNonConsecutiveRevision() {
        AppSnapshot initial = new AppSnapshot(3, data(List.of()), clock);
        SnapshotStore store = new SnapshotStore(initial);
        AppSnapshot skipped = new AppSnapshot(5, data(List.of(bill())), clock);
        AppSnapshot stale = new AppSnapshot(3, data(List.of(bill())), clock);

        assertThrows(IllegalStateException.class,
                () -> store.installCommitted(skipped));
        assertThrows(IllegalStateException.class,
                () -> store.installCommitted(stale));
        assertSame(initial, store.current());
    }

    @Test
    void unexpectedSaveExceptionConfirmedByReloadInstallsCommittedCandidate() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        repository.failure = new IllegalStateException("repository failed after commit");
        repository.confirmAfterFailure = true;
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        success(result);
        assertEquals(1, store.current().revision());
        assertEquals(1, repository.loadCalls);
    }

    @Test
    void unexpectedSaveExceptionWithoutConfirmedCommitRemainsFailure() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        repository.failure = new IllegalStateException("repository failure");
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        Result.Failure<CommitSuccess> failure = failure(result);
        assertEquals(ErrorCode.STORAGE_WRITE_FAILED, failure.code());
        assertSame(initial, store.current());
        assertEquals(1, repository.loadCalls);
    }

    @Test
    void writeFailureConfirmedByReloadInstallsCommittedCandidate() {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        RecordingRepository repository = new RecordingRepository();
        repository.failure = new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                "reported after power-loss boundary");
        repository.confirmAfterFailure = true;
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });

        Result<CommitSuccess> result = coordinator.commit(snapshot -> data(List.of(bill())));

        success(result);
        assertEquals(1, store.current().revision());
        assertEquals(1, repository.loadCalls);
    }

    @Test
    void settingsUpdaterRunsOnlyWhenGateIsAcquired() throws Exception {
        AppSnapshot initial = new AppSnapshot(0, data(List.of()), clock);
        BlockingRepository repository = new BlockingRepository();
        SnapshotStore store = new SnapshotStore(initial);
        CommitCoordinator coordinator = coordinator(store, repository, event -> { });
        CountDownLatch updaterCalled = new CountDownLatch(1);

        Future<Result<CommitSuccess>> first = executor.submit(
                () -> coordinator.commit(snapshot -> data(List.of(bill()))));
        assertTrue(repository.saveEntered.await(5, TimeUnit.SECONDS));
        Result<CommitSuccess> second = coordinator.commitSettings(settings -> {
            updaterCalled.countDown();
            return settings;
        });
        repository.allowSave.countDown();

        success(first.get(5, TimeUnit.SECONDS));
        Result.Failure<CommitSuccess> busy = failure(second);
        assertEquals(ErrorCode.BUSY, busy.code());
        assertEquals(1, updaterCalled.getCount());
        assertEquals(1, repository.saveCalls);
    }

    @SuppressWarnings("unchecked")
    private static Result.Success<CommitSuccess> success(Result<CommitSuccess> result) {
        return (Result.Success<CommitSuccess>) assertInstanceOf(Result.Success.class, result);
    }

    @SuppressWarnings("unchecked")
    private static Result.Failure<CommitSuccess> failure(Result<CommitSuccess> result) {
        return (Result.Failure<CommitSuccess>) assertInstanceOf(Result.Failure.class, result);
    }

    private CommitCoordinator coordinator(SnapshotStore store, DataRepository repository,
                                          DataChangedListener listener) {
        return new CommitCoordinator(store, repository, clock, List.of(listener));
    }

    private AppData data(List<Bill> bills) {
        return DomainFixtures.appData(DomainFixtures.category(), bills, List.of(DomainFixtures.tag()),
                List.of(), DomainFixtures.settings());
    }

    private static Bill bill() {
        return DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                LocalDateTime.of(2026, 11, 18, 12, 0));
    }

    private static class RecordingRepository implements DataRepository {
        private RuntimeException failure;
        private boolean confirmAfterFailure;
        int saveCalls;
        private int loadCalls;
        AppData lastSaved;

        @Override
        public LoadResult load() {
            loadCalls++;
            if (confirmAfterFailure && lastSaved != null) {
                return new LoadResult(lastSaved, LoadResult.Source.MAIN);
            }
            return LoadResult.missing();
        }

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            saveCalls++;
            lastSaved = candidate;
            if (failure != null) {
                throw failure;
            }
            return SaveResult.success();
        }

        @Override
        public LoadResult recoverBackup() {
            throw new UnsupportedOperationException();
        }
    }

    private static final class BlockingRepository extends RecordingRepository {
        private final CountDownLatch saveEntered = new CountDownLatch(1);
        private final CountDownLatch allowSave = new CountDownLatch(1);

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            saveEntered.countDown();
            try {
                if (!allowSave.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("save latch timed out");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError("save interrupted", exception);
            }
            return super.saveSnapshot(candidate);
        }
    }
}
