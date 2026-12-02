package com.starflow.application.importing;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.persistence.DataRepository;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultImportCommitServiceTest {
    private static final Category EXPENSE = DomainFixtures.category();

    @Test
    void commitsBatchAndBillsAtomicallyWithCounts() {
        MemoryRepository repository = new MemoryRepository(data(List.of()));
        SnapshotStore store = new SnapshotStore(new AppSnapshot(0, repository.data, DomainFixtures.CLOCK));
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK,
                List.of());
        DefaultImportCommitService service = new DefaultImportCommitService(coordinator,
                DomainFixtures.CLOCK);
        ImportRowDraft retained = row("r1", 1, true, false, true);
        ImportRowDraft skipped = row("r2", 2, false, false, true);
        ImportRowDraft invalid = rowInvalid("r3", 3);
        ImportCommitCommand command = new ImportCommitCommand(UUID.randomUUID(), 0, fileInfo(),
                List.of(retained, skipped, invalid));

        Result<CommandSuccess<ImportResult>> result = service.commit(command);

        Result.Success<CommandSuccess<ImportResult>> success = assertInstanceOf(Result.Success.class, result);
        ImportResult imported = success.value().value();
        assertEquals(3, imported.batch().totalRows());
        assertEquals(1, imported.batch().acceptedRows());
        assertEquals(1, imported.batch().skippedRows());
        assertEquals(1, imported.batch().invalidRows());
        assertEquals(1, store.current().data().bills().size());
        assertEquals(1, store.current().data().importBatches().size());
        assertEquals(1, store.current().revision());
        assertEquals(com.starflow.domain.enums.ImportStatus.PARTIAL, imported.batch().status());
        assertEquals(1, imported.retainedDuplicateCount());
        assertEquals(1, imported.duplicateSkippedCount());
        assertEquals(java.time.LocalDate.of(2026, 11, 18), imported.latestOccurredDate());
    }

    @Test
    void staleRevisionDoesNotWriteAnything() {
        MemoryRepository repository = new MemoryRepository(data(List.of()));
        SnapshotStore store = new SnapshotStore(new AppSnapshot(4, repository.data, DomainFixtures.CLOCK));
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK,
                List.of());
        DefaultImportCommitService service = new DefaultImportCommitService(coordinator,
                DomainFixtures.CLOCK);

        Result<CommandSuccess<ImportResult>> result = service.commit(new ImportCommitCommand(
                UUID.randomUUID(), 3, fileInfo(), List.of(row("r1", 1, true, false, false))));

        Result.Failure<CommandSuccess<ImportResult>> failure = assertInstanceOf(Result.Failure.class, result);
        assertEquals(ErrorCode.IMPORT_PREVIEW_STALE, failure.code());
        assertTrue(repository.data.bills().isEmpty());
        assertEquals(0, repository.writes);
    }

    @Test
    void noSelectedRowsDoesNotSaveOrCreateBatch() {
        MemoryRepository repository = new MemoryRepository(data(List.of()));
        SnapshotStore store = new SnapshotStore(new AppSnapshot(0, repository.data, DomainFixtures.CLOCK));
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK,
                List.of());
        DefaultImportCommitService service = new DefaultImportCommitService(coordinator,
                DomainFixtures.CLOCK);

        Result<CommandSuccess<ImportResult>> result = service.commit(new ImportCommitCommand(
                UUID.randomUUID(), 0, fileInfo(), List.of(row("r1", 1, false, false, false))));

        Result.Failure<CommandSuccess<ImportResult>> failure = assertInstanceOf(Result.Failure.class, result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertTrue(repository.data.importBatches().isEmpty());
        assertEquals(0, repository.writes);
    }

    @Test
    void repositoryFailureLeavesSnapshotAndDataUnchanged() {
        AppData initial = data(List.of());
        MemoryRepository repository = new MemoryRepository(initial);
        repository.failWrites = true;
        SnapshotStore store = new SnapshotStore(new AppSnapshot(0, initial, DomainFixtures.CLOCK));
        CommitCoordinator coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK,
                List.of());
        DefaultImportCommitService service = new DefaultImportCommitService(coordinator,
                DomainFixtures.CLOCK);

        Result<CommandSuccess<ImportResult>> result = service.commit(new ImportCommitCommand(
                UUID.randomUUID(), 0, fileInfo(), List.of(row("r1", 1, true, false, false))));

        assertInstanceOf(Result.Failure.class, result);
        assertEquals(0, store.current().revision());
        assertTrue(store.current().data().bills().isEmpty());
        assertTrue(repository.data.bills().isEmpty());
    }

    private static ImportRowDraft row(String id, int number, boolean selected, boolean invalid,
                                      boolean duplicate) {
        return new ImportRowDraft(id, number, List.of("raw"), "2026-11-18", "",
                BillType.EXPENSE, "12.00", 1200, "校园午餐", "", PaymentMethod.WECHAT,
                "", null, null, EXPENSE.id(), true, ImportDecisionState.RESOLVED, "",
                duplicate, duplicate ? "与账本已有记录疑似重复" : "", invalid, "", false, selected);
    }

    private static ImportRowDraft rowInvalid(String id, int number) {
        return new ImportRowDraft(id, number, List.of("raw"), "", "", null, "", 0,
                "", "", null, "", null, null, null, true, ImportDecisionState.PENDING, "",
                false, "", true, "中性交易", false, false);
    }

    private static ImportFileInfo fileInfo() {
        return new ImportFileInfo(Path.of("C:/tmp/demo.csv").toAbsolutePath(), "demo.csv", 10,
                BillSource.ALIPAY, ImportFileType.CSV);
    }

    private static AppData data(List<Bill> bills) {
        Settings settings = Settings.defaults(DomainFixtures.NOW.toLocalDate(),
                DomainFixtures.defaultCategory().id());
        return new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, bills,
                List.of(DomainFixtures.defaultCategory(), EXPENSE), List.of(), List.of(), settings);
    }

    private static final class MemoryRepository implements DataRepository {
        private AppData data;
        private int writes;
        private boolean failWrites;

        private MemoryRepository(AppData data) {
            this.data = data;
        }

        @Override
        public LoadResult load() {
            return new LoadResult(data, LoadResult.Source.MAIN);
        }

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            if (failWrites) {
                return SaveResult.failure("测试写入失败");
            }
            writes++;
            data = candidate;
            return SaveResult.success();
        }

        @Override
        public LoadResult recoverBackup() {
            throw new UnsupportedOperationException();
        }
    }
}
