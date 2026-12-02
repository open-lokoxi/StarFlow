package com.starflow.infrastructure.importer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportDeduplicatorTest {
    private static final Category EXPENSE = ImportTestSupport.category("餐饮", CategoryScope.EXPENSE, true);
    private static final Category INCOME = ImportTestSupport.category("工资", CategoryScope.INCOME, true);

    @Test
    void producesStableLowercaseSha256KeyOverNormalizedFields() {
        String key = ImportDeduplicator.dedupKey(LocalDate.of(2026, 11, 18), LocalTime.of(12, 10),
                BillType.EXPENSE, 1250L, "校园午餐");

        assertTrue(key.matches("[0-9a-f]{64}"));
        assertEquals(key, ImportDeduplicator.dedupKey(LocalDate.of(2026, 11, 18), LocalTime.of(12, 10),
                BillType.EXPENSE, 1250L, "  校园午餐 "));
        assertNotEquals(key, ImportDeduplicator.dedupKey(LocalDate.of(2026, 11, 18), null,
                BillType.EXPENSE, 1250L, "校园午餐"));
    }

    @Test
    void ledgerIndexMatchesExactTimeAndFallsBackToDay() {
        Bill bill = ImportTestSupport.bill(EXPENSE, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 10), 1250L, "校园午餐");
        AppSnapshot snapshot = ImportTestSupport.snapshot(List.of(EXPENSE, INCOME), List.of(bill));
        ImportDeduplicator.Index index = ImportDeduplicator.Index.fromLedger(snapshot);

        assertTrue(index.matches(LocalDate.of(2026, 11, 18), LocalTime.of(12, 10),
                BillType.EXPENSE, 1250L, "校园午餐"));
        // date-only 导入按日期兜底，避免“00:00 与 12:10 不同”漏报。
        assertTrue(index.matches(LocalDate.of(2026, 11, 18), null, BillType.EXPENSE, 1250L, "校园午餐"));
        assertFalse(index.matches(LocalDate.of(2026, 11, 18), LocalTime.of(12, 11),
                BillType.EXPENSE, 1250L, "校园午餐"));
        assertFalse(index.matches(LocalDate.of(2026, 11, 19), LocalTime.of(12, 10),
                BillType.EXPENSE, 1250L, "校园午餐"));
        assertFalse(index.matches(LocalDate.of(2026, 11, 18), LocalTime.of(12, 10),
                BillType.INCOME, 1250L, "校园午餐"));
    }

    @Test
    void fileIndexHandlesDateOnlyPreviousRow() {
        ImportDeduplicator.Index index = ImportDeduplicator.Index.empty();
        index.add(LocalDate.of(2026, 11, 18), null, BillType.EXPENSE, 1250L, "校园午餐");

        assertTrue(index.matches(LocalDate.of(2026, 11, 18), LocalTime.of(9, 0),
                BillType.EXPENSE, 1250L, "校园午餐"));
        assertFalse(index.matches(LocalDate.of(2026, 11, 18), LocalTime.of(9, 0),
                BillType.EXPENSE, 1251L, "校园午餐"));
    }
}
