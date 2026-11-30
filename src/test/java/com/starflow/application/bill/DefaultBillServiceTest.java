package com.starflow.application.bill;

import java.time.LocalDate;
import java.time.LocalTime;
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
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Settings;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultBillServiceTest {
    private static final UUID SUBMISSION_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");

    @Test
    void createsPersistsAndReturnsTheSameBillForAnIdenticalSubmission() {
        Fixture fixture = new Fixture();
        CreateBillCommand command = createCommand(SUBMISSION_ID, 1234);

        Result<CommandSuccess<Bill>> first = fixture.service.create(command);
        Result<CommandSuccess<Bill>> second = fixture.service.create(command);
        Result<CommandSuccess<Bill>> conflict = fixture.service.create(createCommand(SUBMISSION_ID, 9999));

        CommandSuccess<Bill> created = success(first);
        CommandSuccess<Bill> existing = success(second);
        assertTrue(created.committed());
        assertFalse(existing.committed());
        assertEquals(1, created.revision());
        assertEquals(created.value().id(), existing.value().id());
        assertEquals(SUBMISSION_ID, existing.value().submissionId());
        assertEquals(BillSource.MANUAL, existing.value().source());
        assertEquals(1, fixture.repository.saveCalls);
        assertEquals(1, fixture.store.current().data().bills().size());

        Result.Failure<CommandSuccess<Bill>> conflictFailure = failure(conflict);
        assertEquals(ErrorCode.SUBMISSION_CONFLICT, conflictFailure.code());
        assertEquals(1, fixture.repository.saveCalls);

        DefaultBillService restarted = fixture.restartedService();
        CommandSuccess<Bill> afterRestart = success(restarted.create(command));
        assertFalse(afterRestart.committed());
        assertEquals(created.value().id(), afterRestart.value().id());
    }

    @Test
    void staleEditAndDeletePreserveTheCurrentSnapshot() {
        Fixture fixture = new Fixture();
        Bill bill = success(fixture.service.create(createCommand(SUBMISSION_ID, 1234))).value();
        AppSnapshot current = fixture.store.current();

        Result<CommandSuccess<Bill>> staleUpdate = fixture.service.update(updateCommand(bill, 0, 9999));
        Result<CommandSuccess<Void>> staleDelete = fixture.service.delete(new DeleteBillCommand(bill.id(), 0));

        assertEquals(ErrorCode.STALE_SNAPSHOT, failure(staleUpdate).code());
        assertEquals(ErrorCode.STALE_SNAPSHOT, failure(staleDelete).code());
        assertSame(current, fixture.store.current());
    }

    @Test
    void editsOnlyEditableFieldsAndDeletesAtTheMatchingRevision() {
        Fixture fixture = new Fixture();
        Bill created = success(fixture.service.create(createCommand(SUBMISSION_ID, 1234))).value();

        Bill updated = success(fixture.service.update(updateCommand(created, 1, 5678))).value();

        assertEquals(created.id(), updated.id());
        assertEquals(created.submissionId(), updated.submissionId());
        assertEquals(created.createdAt(), updated.createdAt());
        assertEquals(created.source(), updated.source());
        assertEquals(5678, updated.amountCent());
        assertEquals(2, fixture.store.current().revision());

        CommandSuccess<Void> deleted = success(fixture.service.delete(
                new DeleteBillCommand(updated.id(), 2)));
        assertTrue(deleted.committed());
        assertTrue(fixture.store.current().data().bills().isEmpty());
        assertEquals(3, fixture.store.current().revision());
    }

    @Test
    void updateReferencesCommitsTheWholeBatchOnce() {
        Fixture fixture = new Fixture();
        Bill first = success(fixture.service.create(createCommand(UUID.randomUUID(), 100))).value();
        Bill second = success(fixture.service.create(createCommand(UUID.randomUUID(), 200))).value();
        UUID replacementCategory = DomainFixtures.defaultCategory().id();
        UpdateBillReferencesCommand command = new UpdateBillReferencesCommand(2, List.of(
                new UpdateBillReferencesCommand.Entry(first.id(), replacementCategory, List.of()),
                new UpdateBillReferencesCommand.Entry(second.id(), replacementCategory, List.of())));

        CommandSuccess<Void> result = success(fixture.service.updateReferences(command));

        assertTrue(result.committed());
        assertEquals(3, result.revision());
        assertTrue(fixture.store.current().data().bills().stream()
                .allMatch(bill -> bill.categoryId().equals(replacementCategory) && bill.tagIds().isEmpty()));
        assertEquals(1, fixture.repository.saveCalls - 2);
    }

    private static CreateBillCommand createCommand(UUID submissionId, long amountCent) {
        return new CreateBillCommand(submissionId, amountCent, BillType.EXPENSE,
                LocalDate.of(2026, 11, 18), LocalTime.of(12, 30, 45), TimePrecision.SECOND,
                "  lunch  ", DomainFixtures.category().id(), List.of(DomainFixtures.tag().id()),
                PaymentMethod.CASH, "  note  ");
    }

    private static UpdateBillCommand updateCommand(Bill bill, long baseRevision, long amountCent) {
        return new UpdateBillCommand(bill.id(), baseRevision, amountCent, bill.type(),
                bill.occurredAt().toLocalDate(), bill.occurredAt().toLocalTime(), bill.timePrecision(),
                "updated", bill.categoryId(), bill.tagIds(), PaymentMethod.WECHAT, "changed");
    }

    @SuppressWarnings("unchecked")
    private static <T> CommandSuccess<T> success(Result<CommandSuccess<T>> result) {
        Result.Success<CommandSuccess<T>> success =
                (Result.Success<CommandSuccess<T>>) assertInstanceOf(Result.Success.class, result);
        return success.value();
    }

    @SuppressWarnings("unchecked")
    private static <T> Result.Failure<CommandSuccess<T>> failure(Result<CommandSuccess<T>> result) {
        return (Result.Failure<CommandSuccess<T>>) assertInstanceOf(Result.Failure.class, result);
    }

    private static final class Fixture {
        private final MemoryRepository repository;
        private final SnapshotStore store;
        private final CommitCoordinator coordinator;
        private final DefaultBillService service;

        private Fixture() {
            AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                    List.of(DomainFixtures.defaultCategory(), DomainFixtures.category()),
                    List.of(DomainFixtures.tag()), List.of(),
                    Settings.defaults(DomainFixtures.NOW.toLocalDate(),
                            DomainFixtures.defaultCategory().id()));
            repository = new MemoryRepository(data);
            store = new SnapshotStore(new AppSnapshot(0, data, DomainFixtures.CLOCK));
            coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK, List.of());
            service = new DefaultBillService(store, coordinator, DomainFixtures.CLOCK);
        }

        private DefaultBillService restartedService() {
            SnapshotStore restartedStore = new SnapshotStore(
                    new AppSnapshot(store.current().revision(), repository.data, DomainFixtures.CLOCK));
            CommitCoordinator restartedCoordinator = new CommitCoordinator(restartedStore, repository,
                    DomainFixtures.CLOCK, List.of());
            return new DefaultBillService(restartedStore, restartedCoordinator, DomainFixtures.CLOCK);
        }
    }

    private static final class MemoryRepository implements DataRepository {
        private AppData data;
        private int saveCalls;

        private MemoryRepository(AppData data) {
            this.data = data;
        }

        @Override
        public LoadResult load() {
            return new LoadResult(data, LoadResult.Source.MAIN);
        }

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            saveCalls++;
            data = candidate;
            return SaveResult.success();
        }

        @Override
        public LoadResult recoverBackup() {
            throw new UnsupportedOperationException();
        }
    }
}
