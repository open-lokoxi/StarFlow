package com.starflow.ui.component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CategorySelectorTest {
    @Test
    void incompatibleSelectionClearsWhenTypeChanges() throws Exception {
        CategorySelector selector = new CategorySelector();
        SwingUtilities.invokeAndWait(() -> {
            selector.setData(List.of(DomainFixtures.category(), DomainFixtures.incomeCategory(),
                    DomainFixtures.defaultCategory()), Map.of(DomainFixtures.category().id(), 3));
            selector.setBillType(BillType.EXPENSE);
            selector.setSelected(DomainFixtures.category().id());
            selector.setBillType(BillType.INCOME);
            assertNull(selector.selectedId());
        });
    }

    @Test
    void selectionChangeProvidesNameForAutofill() throws Exception {
        CategorySelector selector = new CategorySelector();
        SwingUtilities.invokeAndWait(() -> {
            selector.setData(List.of(DomainFixtures.category(), DomainFixtures.incomeCategory(),
                    DomainFixtures.defaultCategory()), Map.of());
            selector.setBillType(BillType.EXPENSE);
            selector.setSelected(DomainFixtures.category().id());
            assertEquals(DomainFixtures.category().id(), selector.selectedId());
            assertEquals("餐饮", selector.selectedName());
        });
    }

    @Test
    void nullBillTypeShowsBothIncomeAndExpenseCategories() throws Exception {
        CategorySelector selector = new CategorySelector();
        SwingUtilities.invokeAndWait(() -> {
            selector.setData(List.of(DomainFixtures.category(), DomainFixtures.incomeCategory(),
                    DomainFixtures.defaultCategory()), Map.of());
            selector.setBillType(null);
            selector.simulateSearchForTest("");
            assertEquals(3, selector.candidateCountForTest());
        });
    }

    @Test
    void filterModeEmitsMultipleSelectionsAndExcludesChosenIds() throws Exception {
        CategorySelector selector = new CategorySelector();
        java.util.Set<UUID> emitted = new java.util.LinkedHashSet<>();
        SwingUtilities.invokeAndWait(() -> {
            selector.setData(List.of(DomainFixtures.category(), DomainFixtures.incomeCategory(),
                    DomainFixtures.defaultCategory()), Map.of());
            selector.setBillType(null);
            selector.setPlaceholderText("搜索或选择分类…");
            selector.setSelectionClearsAutomatically(true);
            selector.setSelectionChanged((id, name) -> emitted.add(id));

            selector.simulateSearchForTest("餐");
            assertEquals(1, selector.candidateCountForTest());
            selector.selectFirstCandidateForTest();
            assertEquals(java.util.Set.of(DomainFixtures.category().id()), emitted);
            assertNull(selector.selectedId());
            assertEquals("", selector.searchField().getText());

            selector.setExcludedIds(java.util.Set.of(DomainFixtures.category().id()));
            selector.simulateSearchForTest("");
            assertEquals(2, selector.candidateCountForTest());
            assertEquals("搜索或选择分类…",
                    selector.searchField().getClientProperty("JTextField.placeholderText"));
        });
    }

    @Test
    void offersCreateOptionAndBlocksDisabledNameConflict() throws Exception {
        com.starflow.domain.model.Category disabled = new com.starflow.domain.model.Category(
                UUID.randomUUID(), "旧医疗", com.starflow.domain.enums.CategoryScope.EXPENSE,
                null, "#888888", false, false, DomainFixtures.NOW, DomainFixtures.NOW);
        AtomicReference<String> created = new AtomicReference<>();
        AtomicReference<String> conflict = new AtomicReference<>();
        CategorySelector selector = new CategorySelector();
        SwingUtilities.invokeAndWait(() -> {
            selector.setData(List.of(DomainFixtures.category(), disabled), Map.of());
            selector.setBillType(BillType.EXPENSE);
            selector.setCreateEnabled(true);
            selector.setCreateRequest(created::set);
            selector.setConflictHandler(conflict::set);

            selector.simulateSearchForTest("咖啡饮品");
            assertTrue(selector.hasCreateOptionForTest());
            assertFalse(selector.hasDisabledConflictForTest());
            selector.triggerCreateOrConflictForTest();
            assertEquals("咖啡饮品", created.get());
            assertNull(conflict.get());

            created.set(null);
            selector.simulateSearchForTest("旧医疗");
            assertFalse(selector.hasCreateOptionForTest());
            assertTrue(selector.hasDisabledConflictForTest());
            selector.triggerCreateOrConflictForTest();
            assertNull(created.get());
            assertTrue(conflict.get() != null && conflict.get().contains("停用"));
        });
    }
}
