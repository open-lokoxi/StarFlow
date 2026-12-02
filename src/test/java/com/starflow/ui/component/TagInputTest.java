package com.starflow.ui.component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.domain.model.Tag;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TagInputTest {
    @Test
    void compactModeHidesChipsAndSupportsMultiSelectFiltering() throws Exception {
        Tag first = DomainFixtures.tag();
        Tag second = new Tag(UUID.randomUUID(), "周末", "#123456", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        TagInput input = new TagInput();
        java.util.concurrent.atomic.AtomicInteger changes = new java.util.concurrent.atomic.AtomicInteger();
        SwingUtilities.invokeAndWait(() -> {
            input.setTags(List.of(first, second));
            input.setChipsVisible(false);
            input.setPlaceholderText("搜索或选择标签…");
            input.setChanged(changes::incrementAndGet);

            assertEquals("搜索或选择标签…",
                    input.inputField().getClientProperty("JTextField.placeholderText"));
            input.simulateSearchForTest("");
            input.selectFirstCandidateForTest();
            input.simulateSearchForTest("");
            input.selectFirstCandidateForTest();

            assertEquals(2, input.selectedIds().size());
            assertEquals(2, changes.get());
            assertFalse(input.chipsVisible());
            assertEquals("添加标签…",
                    input.inputField().getClientProperty("JTextField.placeholderText"));
        });
    }

    @Test
    void offersInlineCreateAndBlocksDisabledDuplicateTag() throws Exception {
        Tag active = DomainFixtures.tag();
        Tag disabled = new Tag(UUID.randomUUID(), "旧标签", "#999999", false,
                DomainFixtures.NOW, DomainFixtures.NOW);
        AtomicReference<String> created = new AtomicReference<>();
        AtomicReference<String> conflict = new AtomicReference<>();
        TagInput input = new TagInput();

        SwingUtilities.invokeAndWait(() -> {
            input.setTags(List.of(active, disabled));
            input.setCreateEnabled(true);
            input.setCreateRequest(created::set);
            input.setConflictHandler(conflict::set);

            input.simulateSearchForTest("周末聚餐");
            assertTrue(input.hasCreateOptionForTest());
            assertFalse(input.hasDisabledConflictForTest());
            input.triggerCreateOrConflictForTest();
            assertEquals("周末聚餐", created.get());
            assertNull(conflict.get());

            created.set(null);
            input.simulateSearchForTest("旧标签");
            assertFalse(input.hasCreateOptionForTest());
            assertTrue(input.hasDisabledConflictForTest());
            input.triggerCreateOrConflictForTest();
            assertNull(created.get());
            assertTrue(conflict.get() != null && conflict.get().contains("停用"));
        });
    }
}
