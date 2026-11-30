package com.starflow.application.metadata;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DefaultBillService;
import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultMetadataServiceTest {
    @Test
    void defaultCategoriesMustRemainEnabledAndDeletable() {
        Fixture fixture = new Fixture();
        UUID defaultCategoryId = DomainFixtures.defaultCategory().id();

        Result<CommandSuccess<Category>> disabled = fixture.metadata.setCategoryEnabled(
                new SetCategoryEnabledCommand(defaultCategoryId, 0, false));
        Result<CommandSuccess<Void>> deleted = fixture.metadata.deleteCategory(
                new DeleteCategoryCommand(defaultCategoryId, 0, true, null, null));

        assertEquals(ErrorCode.REFERENCE_CONFLICT, failure(disabled).code());
        assertEquals(ErrorCode.REFERENCE_CONFLICT, failure(deleted).code());
        assertEquals(0, fixture.store.current().revision());
    }

    @Test
    void switchesDefaultsOnlyToEnabledCompatibleCategories() {
        Fixture fixture = new Fixture();
        UUID income = DomainFixtures.incomeCategory().id();
        UUID expense = DomainFixtures.category().id();

        CommandSuccess<Settings> committed = success(fixture.metadata.setDefaultCategories(
                new SetDefaultCategoriesCommand(0, income, expense)));

        assertTrue(committed.committed());
        assertEquals(income, committed.value().defaultIncomeCategoryId());
        assertEquals(expense, committed.value().defaultExpenseCategoryId());

        Result<CommandSuccess<Settings>> incompatible = fixture.metadata.setDefaultCategories(
                new SetDefaultCategoriesCommand(1, expense, income));
        assertEquals(ErrorCode.REFERENCE_CONFLICT, failure(incompatible).code());
    }

    @Test
    void categoryDeleteMigratesBillsAndClearsLastFilter() {
        Fixture fixture = new Fixture();
        Bill bill = success(fixture.bills.create(createBillCommand())).value();

        CommandSuccess<Void> result = success(fixture.metadata.deleteCategory(
                new DeleteCategoryCommand(DomainFixtures.category().id(), 1, true, null, null)));

        assertTrue(result.committed());
        Bill migrated = fixture.store.current().data().bills().getFirst();
        assertEquals(bill.id(), migrated.id());
        assertEquals(DomainFixtures.defaultCategory().id(), migrated.categoryId());
        assertEquals(null, fixture.store.current().data().settings().lastCategoryId());
        assertFalse(fixture.store.current().categoriesById()
                .containsKey(DomainFixtures.category().id()));
    }

    @Test
    void tagDeleteClearsBillAndPreferenceReferencesAtomically() {
        Fixture fixture = new Fixture();
        Bill bill = success(fixture.bills.create(createBillCommand())).value();

        CommandSuccess<Void> result = success(fixture.metadata.deleteTag(
                new DeleteTagCommand(DomainFixtures.tag().id(), 1, true)));

        assertTrue(result.committed());
        assertEquals(List.of(), fixture.store.current().data().bills().getFirst().tagIds());
        assertEquals(List.of(), fixture.store.current().data().settings().lastTagIds());
        assertEquals(bill.id(), fixture.store.current().data().bills().getFirst().id());
    }

    @Test
    void failedTagDeleteLeavesTagAndBillReferencesUntouched() {
        Fixture fixture = new Fixture();
        success(fixture.bills.create(createBillCommand()));
        fixture.repository.failure = new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                "injected failure");

        Result<CommandSuccess<Void>> failed = fixture.metadata.deleteTag(
                new DeleteTagCommand(DomainFixtures.tag().id(), 1, true));

        assertEquals(ErrorCode.STORAGE_WRITE_FAILED, failure(failed).code());
        assertEquals(1, fixture.store.current().revision());
        assertTrue(fixture.store.current().tagsById().containsKey(DomainFixtures.tag().id()));
        assertEquals(List.of(DomainFixtures.tag().id()),
                fixture.store.current().data().bills().getFirst().tagIds());
    }

    @Test
    void disabledReferencesAreReportedAndStaleEditsAreRejected() {
        Fixture fixture = new Fixture();
        success(fixture.bills.create(createBillCommand()));
        success(fixture.metadata.setTagEnabled(new SetTagEnabledCommand(
                DomainFixtures.tag().id(), 1, false)));

        DisabledReferenceReport report = fixture.usage.disabledReferenceReport();
        Result<CommandSuccess<Category>> stale = fixture.metadata.updateCategory(
                new UpdateCategoryCommand(DomainFixtures.category().id(), 1, "renamed",
                        CategoryScope.EXPENSE, null, "#B97559"));

        assertEquals(1, report.affectedBillCount());
        assertEquals(1, report.disabledTagCount());
        assertEquals(1, report.bills().getFirst().tagIds().size());
        assertEquals(ErrorCode.STALE_SNAPSHOT, failure(stale).code());
    }

    private static CreateBillCommand createBillCommand() {
        return new CreateBillCommand(UUID.randomUUID(), 1000, BillType.EXPENSE,
                LocalDate.of(2026, 11, 18), null, TimePrecision.DATE, "lunch",
                DomainFixtures.category().id(), List.of(DomainFixtures.tag().id()), null, "");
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
        private final DefaultBillService bills;
        private final DefaultMetadataService metadata;
        private final DefaultMetadataUsageService usage;
        private final CommitCoordinator coordinator;

        private Fixture() {
            Settings defaults = Settings.defaults(DomainFixtures.NOW.toLocalDate(),
                    DomainFixtures.defaultCategory().id());
            Settings initialSettings = new Settings(defaults.lastViewMode(), defaults.lastSelectedDate(),
                    defaults.lastCalendarMetric(), DomainFixtures.category().id(),
                    List.of(DomainFixtures.tag().id()), defaults.defaultIncomeCategoryId(),
                    defaults.defaultExpenseCategoryId());
            AppData initialData = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                    List.of(DomainFixtures.defaultCategory(), DomainFixtures.category(),
                            DomainFixtures.incomeCategory()),
                    List.of(DomainFixtures.tag()), List.of(), initialSettings);
            repository = new MemoryRepository(initialData);
            store = new SnapshotStore(new AppSnapshot(0, initialData, DomainFixtures.CLOCK));
            coordinator = new CommitCoordinator(store, repository, DomainFixtures.CLOCK, List.of());
            bills = new DefaultBillService(store, coordinator, DomainFixtures.CLOCK);
            metadata = new DefaultMetadataService(coordinator, DomainFixtures.CLOCK);
            usage = new DefaultMetadataUsageService(store);
        }
    }

    private static final class MemoryRepository implements DataRepository {
        private AppData data;
        private RuntimeException failure;

        private MemoryRepository(AppData data) {
            this.data = data;
        }

        @Override
        public LoadResult load() {
            return new LoadResult(data, LoadResult.Source.MAIN);
        }

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            if (failure != null) {
                throw failure;
            }
            data = candidate;
            return SaveResult.success();
        }

        @Override
        public LoadResult recoverBackup() {
            throw new UnsupportedOperationException();
        }
    }
}
