package com.starflow.application.metadata;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.CategoryScope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MetadataCommandsTest {

    @Test
    void normalizesCategoryAndTagInputs() {
        CreateCategoryCommand category = new CreateCategoryCommand("  餐饮  ", CategoryScope.EXPENSE,
                "  ", "#B97559", true);
        CreateTagCommand tag = new CreateTagCommand("  校园  ", "#65846A", true);

        assertEquals("餐饮", category.name());
        assertEquals(null, category.iconKey());
        assertEquals("校园", tag.name());
    }

    @Test
    void rejectsBlankNamesAndNegativeBaseRevision() {
        assertThrows(IllegalArgumentException.class,
                () -> new CreateCategoryCommand(" ", CategoryScope.EXPENSE, null, "#B97559", true));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTagCommand(UUID.randomUUID(), -1, "标签", "#65846A"));
        assertThrows(IllegalArgumentException.class,
                () -> new SetDefaultCategoriesCommand(-1, UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    void defaultCategoryCommandRequiresBothDefaults() {
        assertThrows(NullPointerException.class,
                () -> new SetDefaultCategoriesCommand(0, null, UUID.randomUUID()));
        assertThrows(NullPointerException.class,
                () -> new SetDefaultCategoriesCommand(0, UUID.randomUUID(), null));
    }

    @Test
    void deleteCommandsRequireExplicitConfirmation() {
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,
                () -> new DeleteTagCommand(id, 0, false));
        assertThrows(IllegalArgumentException.class,
                () -> new DeleteCategoryCommand(id, 0, false, null, null));
        assertEquals(true, new DeleteCategoryCommand(id, 0, true, null, null).confirmed());
    }
}
