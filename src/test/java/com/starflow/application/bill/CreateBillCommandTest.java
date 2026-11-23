package com.starflow.application.bill;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.TimePrecision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CreateBillCommandTest {

    @Test
    void normalizesNoteAndCopiesTags() {
        List<UUID> tags = new ArrayList<>(List.of(UUID.randomUUID()));
        CreateBillCommand command = new CreateBillCommand(UUID.randomUUID(), 100, BillType.EXPENSE,
                LocalDate.of(2026, 11, 20), null, TimePrecision.DATE, "午餐",
                UUID.randomUUID(), tags, null, null);
        tags.add(UUID.randomUUID());

        assertEquals("", command.note());
        assertEquals(1, command.tagIds().size());
        assertThrows(UnsupportedOperationException.class, () -> command.tagIds().add(UUID.randomUUID()));
    }

    @Test
    void requiresSubmissionIdAndValidTimePrecision() {
        assertThrows(NullPointerException.class, () -> new CreateBillCommand(null, 100, BillType.EXPENSE,
                LocalDate.of(2026, 11, 20), null, TimePrecision.DATE, "午餐",
                UUID.randomUUID(), List.of(), null, ""));
        assertThrows(IllegalArgumentException.class, () -> new CreateBillCommand(UUID.randomUUID(), 100,
                BillType.EXPENSE, LocalDate.of(2026, 11, 20), null, TimePrecision.SECOND, "午餐",
                UUID.randomUUID(), List.of(), null, ""));
        assertThrows(IllegalArgumentException.class, () -> new CreateBillCommand(UUID.randomUUID(), 100,
                BillType.EXPENSE, LocalDate.of(2026, 11, 20), LocalTime.NOON, TimePrecision.DATE, "午餐",
                UUID.randomUUID(), List.of(), null, ""));
    }

    @Test
    void rejectsDuplicateTagIds() {
        UUID tag = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new CreateBillCommand(UUID.randomUUID(), 100,
                BillType.EXPENSE, LocalDate.of(2026, 11, 20), null, TimePrecision.DATE, "午餐",
                UUID.randomUUID(), List.of(tag, tag), null, ""));
    }
}
