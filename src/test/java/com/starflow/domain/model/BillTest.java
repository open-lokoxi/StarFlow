package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BillTest {
    @Test
    void validatesDatePrecisionAndRejectsFutureDate() {
        Bill bill = DomainFixtures.bill();
        assertEquals(TimePrecision.SECOND, bill.timePrecision());
        assertDoesNotThrow(() -> Bill.requireNotFuture(bill.occurredAt().toLocalDate(), DomainFixtures.CLOCK));
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.NOW, TimePrecision.DATE, "午餐",
                DomainFixtures.category().id(), List.of(), null, "", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void rejectsInvalidAmountAndTextLimits() {
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 0,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(), null, "", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW));
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, " ",
                DomainFixtures.category().id(), List.of(), null, "", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW));
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(), null, "😀".repeat(501), BillSource.MANUAL,
                null, null, DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void copiesTagsAndRejectsDuplicatesAndMoreThanTen() {
        List<UUID> input = new ArrayList<>();
        input.add(DomainFixtures.tag().id());
        Bill bill = new Bill(UUID.randomUUID(), UUID.randomUUID(), 100, BillType.EXPENSE,
                DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), input, null, "", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertEquals(List.of(DomainFixtures.tag().id()), bill.tagIds());
        input.add(UUID.randomUUID());
        assertEquals(1, bill.tagIds().size());
        assertThrows(UnsupportedOperationException.class, () -> bill.tagIds().add(UUID.randomUUID()));
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(DomainFixtures.tag().id(), DomainFixtures.tag().id()),
                null, "", BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW));
        List<UUID> eleven = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            eleven.add(UUID.randomUUID());
        }
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), eleven, null, "", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void validatesSourceAndImportBatchRelationship() {
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.MANUAL, DomainFixtures.batch().id(), null, DomainFixtures.NOW, DomainFixtures.NOW));
        assertThrows(DomainValidationException.class, () -> new Bill(UUID.randomUUID(), UUID.randomUUID(), 100,
                BillType.EXPENSE, DomainFixtures.bill().occurredAt(), TimePrecision.SECOND, "午餐",
                DomainFixtures.category().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.ALIPAY, null, null, DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void validatesDeduplicationKeyAndUpdatesWithoutChangingIdentity() {
        Bill original = DomainFixtures.bill();
        Bill updated = original.withUpdatedAt(DomainFixtures.NOW.plusSeconds(1));
        assertEquals(original.id(), updated.id());
        assertEquals(original.createdAt(), updated.createdAt());
        assertThrows(DomainValidationException.class, () -> new Bill(original.id(),
                original.submissionId(), original.amountCent(),
                original.type(), original.occurredAt(), original.timePrecision(), original.merchantOrPurpose(),
                original.categoryId(), original.tagIds(), original.paymentMethod(), original.note(),
                original.source(), original.importBatchId(), "ABC", original.createdAt(), original.updatedAt()));
    }
}
