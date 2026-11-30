package com.starflow.application.entry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryDraftTest {

    @Test
    void keepsSubmissionIdAndCopiesTags() {
        UUID submissionId = UUID.randomUUID();
        List<UUID> tags = new ArrayList<>(List.of(UUID.randomUUID()));
        EntryDraft draft = new EntryDraft(submissionId, BillType.EXPENSE, "12.30", "2026-11-19",
                "", "午餐", UUID.randomUUID(), tags, "", "");

        tags.add(UUID.randomUUID());

        assertEquals(submissionId, draft.submissionId());
        assertEquals(1, draft.tagIds().size());
        assertThrows(UnsupportedOperationException.class, () -> draft.tagIds().add(UUID.randomUUID()));
    }

    @Test
    void requiresSubmissionIdAndRejectsDuplicateTags() {
        UUID tag = UUID.randomUUID();
        assertThrows(NullPointerException.class, () -> new EntryDraft(null, BillType.EXPENSE,
                "1.00", "2026-11-19", "", "午餐", null, List.of(), "", ""));
        assertThrows(IllegalArgumentException.class, () -> new EntryDraft(UUID.randomUUID(),
                BillType.EXPENSE, "1.00", "2026-11-19", "", "午餐", null,
                List.of(tag, tag), "", ""));
    }

    @Test
    void legacyConstructorGeneratesDistinctSubmissionIds() {
        EntryDraft first = new EntryDraft(BillType.EXPENSE, "1.00", "2026-11-19", "", "午餐", "", "");
        EntryDraft second = new EntryDraft(BillType.EXPENSE, "1.00", "2026-11-19", "", "午餐", "", "");

        assertNotEquals(first.submissionId(), second.submissionId());
        assertEquals(null, first.categoryId());
        assertTrue(first.tagIds().isEmpty());
    }
}
