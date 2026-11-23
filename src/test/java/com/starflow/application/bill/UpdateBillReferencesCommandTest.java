package com.starflow.application.bill;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpdateBillReferencesCommandTest {

    @Test
    void rejectsEmptyDuplicateAndOversizedBatches() {
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateBillReferencesCommand(0, List.of()));
        UUID billId = UUID.randomUUID();
        UpdateBillReferencesCommand.Entry entry = entry(billId);
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateBillReferencesCommand(0, List.of(entry, entry)));

        List<UpdateBillReferencesCommand.Entry> tooMany = new ArrayList<>();
        for (int i = 0; i <= UpdateBillReferencesCommand.MAX_ENTRIES; i++) {
            tooMany.add(entry(UUID.randomUUID()));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateBillReferencesCommand(0, tooMany));
    }

    @Test
    void copiesEntriesAndNormalizesEachTagList() {
        List<UpdateBillReferencesCommand.Entry> entries = new ArrayList<>();
        entries.add(entry(UUID.randomUUID()));
        UpdateBillReferencesCommand command = new UpdateBillReferencesCommand(3, entries);
        entries.clear();

        assertEquals(1, command.entries().size());
        assertEquals(List.of(), command.entries().getFirst().tagIds());
        assertThrows(UnsupportedOperationException.class, () -> command.entries().add(entry(UUID.randomUUID())));
    }

    private static UpdateBillReferencesCommand.Entry entry(UUID billId) {
        return new UpdateBillReferencesCommand.Entry(billId, UUID.randomUUID(), List.of());
    }
}
