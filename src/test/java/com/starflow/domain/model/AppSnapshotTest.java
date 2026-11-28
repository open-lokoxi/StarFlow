package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppSnapshotTest {
    @Test
    void indexesValidRelationshipsAndKeepsRevision() {
        AppData data = DomainFixtures.appData(DomainFixtures.category(),
                List.of(DomainFixtures.bill()), List.of(DomainFixtures.tag()), List.of(),
                DomainFixtures.settings());
        AppSnapshot snapshot = new AppSnapshot(4, data);
        assertEquals(4, snapshot.revision());
        assertEquals(DomainFixtures.category(), snapshot.categoriesById().get(DomainFixtures.category().id()));
        assertEquals(DomainFixtures.tag(), snapshot.tagsById().get(DomainFixtures.tag().id()));
    }

    @Test
    void rejectsDuplicateIdsAndDanglingReferences() {
        UUID categoryId = DomainFixtures.category().id();
        Bill bill = DomainFixtures.bill(UUID.randomUUID(), UUID.randomUUID(), DomainFixtures.zeroTime());
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(bill), List.of(), List.of(),
                        DomainFixtures.settings())));
        Bill missingTag = new Bill(DomainFixtures.bill().id(), UUID.randomUUID(), 100, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 0), DomainFixtures.bill().timePrecision(), "午餐",
                categoryId, List.of(UUID.randomUUID()), null, "", DomainFixtures.bill().source(), null,
                null, DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(missingTag), List.of(), List.of(),
                        DomainFixtures.settings())));
        Category duplicateCategory = new Category(categoryId, "交通", DomainFixtures.category().scope(),
                null, "#65846A", true, false, DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                        List.of(DomainFixtures.category(), duplicateCategory), List.of(), List.of(),
                        DomainFixtures.settings())));
    }

    @Test
    void rejectsDuplicateSubmissionIds() {
        Bill first = DomainFixtures.bill();
        Bill second = new Bill(UUID.randomUUID(), first.submissionId(), first.amountCent(), first.type(),
                first.occurredAt(), first.timePrecision(), first.merchantOrPurpose(), first.categoryId(),
                first.tagIds(), first.paymentMethod(), first.note(), first.source(), first.importBatchId(),
                first.dedupKey(), first.createdAt(), first.updatedAt());

        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(first, second),
                        List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings())));
    }

    @Test
    void rejectsIncompatibleCategoryAndMissingImportBatch() {
        Bill income = new Bill(UUID.randomUUID(), UUID.randomUUID(), 100, BillType.INCOME,
                LocalDateTime.of(2026, 11, 18, 12, 0), DomainFixtures.bill().timePrecision(), "工资",
                DomainFixtures.category().id(), List.of(), null, "", DomainFixtures.bill().source(),
                null, null, DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(income), List.of(), List.of(),
                        DomainFixtures.settings())));
        Bill imported = new Bill(UUID.randomUUID(), UUID.randomUUID(), 100, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 0), DomainFixtures.bill().timePrecision(), "午餐",
                DomainFixtures.category().id(), List.of(), null, "", com.starflow.domain.enums.BillSource.ALIPAY,
                DomainFixtures.batch().id(), null, DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(imported), List.of(), List.of(),
                        DomainFixtures.settings())));
    }

    @Test
    void rejectsDuplicateCategoryAndTagNamesIgnoringLatinCase() {
        Category first = DomainFixtures.category();
        Category duplicate = new Category(UUID.randomUUID(), first.name(), first.scope(), null,
                "#65846A", true, false, DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppData(AppData.CURRENT_SCHEMA_VERSION,
                DomainFixtures.NOW, List.of(), List.of(first, duplicate), List.of(),
                List.of(), DomainFixtures.settings()));

        Tag firstTag = DomainFixtures.tag();
        Tag duplicateTag = new Tag(UUID.randomUUID(), "Campus", "#65846A", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        Tag sameTag = new Tag(UUID.randomUUID(), "campus", "#65846A", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppData(AppData.CURRENT_SCHEMA_VERSION,
                DomainFixtures.NOW, List.of(), List.of(DomainFixtures.category()),
                List.of(firstTag, duplicateTag, sameTag),
                List.of(), DomainFixtures.settings()));
    }
    @Test
    void rejectsBillDatedAfterInjectedToday() {
        Bill future = DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                LocalDateTime.of(2026, 11, 20, 0, 0));
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(future), List.of(), List.of(),
                        DomainFixtures.settings()), DomainFixtures.CLOCK));
    }

    @Test
    void defaultFactoryProducesSnapshotCompatibleData() {
        AppData defaults = com.starflow.bootstrap.DefaultAppDataFactory.create(DomainFixtures.CLOCK);
        AppSnapshot snapshot = new AppSnapshot(0, defaults, DomainFixtures.CLOCK);
        assertEquals(10, snapshot.categoriesById().size());
        assertTrue(snapshot.data().bills().isEmpty());
    }
    @Test
    void rejectsBillWhenImportBatchPlatformDiffersFromSource() {
        ImportBatch batch = DomainFixtures.batch();
        Bill imported = new Bill(UUID.randomUUID(), UUID.randomUUID(), 100, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 0), com.starflow.domain.enums.TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(), null, "",
                com.starflow.domain.enums.BillSource.WECHAT, batch.id(), null,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertThrows(DomainValidationException.class, () -> new AppSnapshot(0,
                DomainFixtures.appData(DomainFixtures.category(), List.of(imported), List.of(),
                        List.of(batch), DomainFixtures.settings()), DomainFixtures.CLOCK));
    }
    @Test
    void cleansOnlyInvalidPreferenceReferences() {
        Settings settings = new Settings(ViewMode.WEEK, DomainFixtures.NOW.toLocalDate(),
                CalendarMetric.TOTAL, UUID.randomUUID(), List.of(DomainFixtures.tag().id(), UUID.randomUUID()),
                DomainFixtures.settings().defaultIncomeCategoryId(),
                DomainFixtures.settings().defaultExpenseCategoryId());
        AppSnapshot snapshot = new AppSnapshot(1, DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(DomainFixtures.tag()), List.of(), settings));
        AppData cleaned = snapshot.cleanedPreferences();
        assertNull(cleaned.settings().lastCategoryId());
        assertEquals(List.of(DomainFixtures.tag().id()), cleaned.settings().lastTagIds());
        assertEquals(ViewMode.WEEK, cleaned.settings().lastViewMode());
        assertTrue(cleaned.bills().isEmpty());
    }
}
