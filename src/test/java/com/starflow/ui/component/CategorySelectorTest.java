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
import static org.junit.jupiter.api.Assertions.assertNull;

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
        AtomicReference<String> name = new AtomicReference<>();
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
}
