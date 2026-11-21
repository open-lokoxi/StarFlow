package com.starflow.application.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;

class BillQueryTest {
    private static final UUID FIRST_TAG = UUID.fromString("22222222-2222-4222-8222-222222222221");
    private static final UUID SECOND_TAG = UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Test
    void noneHasNoFilters() {
        BillQuery query = BillQuery.none();

        assertTrue(query.isUnfiltered());
        assertNull(query.type());
        assertNull(query.categoryId());
        assertNull(query.keyword());
        assertNull(query.importBatchId());
        assertTrue(query.tagIds().isEmpty());
    }

    @Test
    void anySetDimensionIsNoLongerUnfiltered() {
        assertFalse(new BillQuery(BillType.INCOME, null, List.of(), null, null).isUnfiltered());
        assertFalse(new BillQuery(null, FIRST_TAG, List.of(), null, null).isUnfiltered());
        assertFalse(new BillQuery(null, null, List.of(FIRST_TAG), null, null).isUnfiltered());
        assertFalse(new BillQuery(null, null, List.of(), "餐", null).isUnfiltered());
        assertFalse(new BillQuery(null, null, List.of(), null, FIRST_TAG).isUnfiltered());
    }

    @Test
    void deduplicatesTagIdsPreservingSelectionOrder() {
        BillQuery query = new BillQuery(null, null, List.of(SECOND_TAG, FIRST_TAG, SECOND_TAG),
                null, null);

        assertEquals(List.of(SECOND_TAG, FIRST_TAG), query.tagIds());
    }

    @Test
    void exposesImmutableTagIds() {
        BillQuery query = new BillQuery(null, null, List.of(FIRST_TAG), null, null);

        assertThrows(UnsupportedOperationException.class, () -> query.tagIds().add(SECOND_TAG));
    }

    @Test
    void trimsKeywordAndTreatsBlankKeywordAsNoFilter() {
        assertEquals("午餐", new BillQuery(null, null, List.of(), "  午餐  ", null).keyword());
        assertNull(new BillQuery(null, null, List.of(), "   ", null).keyword());
        assertNull(new BillQuery(null, null, List.of(), "", null).keyword());
    }

    @Test
    void rejectsNullTagCollectionOrNullElement() {
        assertThrows(IllegalArgumentException.class,
                () -> new BillQuery(null, null, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new BillQuery(null, null, Arrays.asList(FIRST_TAG, null), null, null));
    }
}
