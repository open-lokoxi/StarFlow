package com.starflow.domain.model;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CategoryTest {
    @Test
    void trimsNameAndNormalizesColor() {
        Category category = new Category(DomainFixtures.category().id(), "  餐饮  ",
                DomainFixtures.category().scope(), " utensils ", "#b97559", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertEquals("餐饮", category.name());
        assertEquals("#B97559", category.colorHex());
        assertEquals("utensils", category.iconKey());
    }

    @Test
    void countsUnicodeCodePointsNotUtf16Units() {
        String emojiName = "😀".repeat(30);
        Category category = new Category(DomainFixtures.category().id(), emojiName,
                DomainFixtures.category().scope(), null, "#B97559", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertEquals(30, category.name().codePointCount(0, category.name().length()));
        assertThrows(DomainValidationException.class, () -> new Category(DomainFixtures.category().id(),
                emojiName + "😀", DomainFixtures.category().scope(), null, "#B97559", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void rejectsInvalidColorLengthAndTimestampOrder() {
        assertThrows(DomainValidationException.class, () -> new Category(DomainFixtures.category().id(),
                "餐饮", DomainFixtures.category().scope(), null, "red", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW));
        assertThrows(DomainValidationException.class, () -> new Category(DomainFixtures.category().id(),
                "餐饮", DomainFixtures.category().scope(), null, "#B97559", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW.minusSeconds(1)));
    }

    @Test
    void rejectsNegativeSortOrderAndBlankName() {
        assertThrows(DomainValidationException.class, () -> new Category(DomainFixtures.category().id(),
                " ", DomainFixtures.category().scope(), null, "#B97559", true, false, 0,
                DomainFixtures.NOW, DomainFixtures.NOW));
        assertThrows(DomainValidationException.class, () -> new Category(DomainFixtures.category().id(),
                "餐饮", DomainFixtures.category().scope(), null, "#B97559", true, false, -1,
                DomainFixtures.NOW, DomainFixtures.NOW));
    }

    @Test
    void keepsBuiltInFlagAsMetadataOnly() {
        assertFalse(DomainFixtures.category().builtIn());
        Category builtIn = new Category(DomainFixtures.category().id(), "餐饮",
                DomainFixtures.category().scope(), null, "#B97559", false, true, 0,
                DomainFixtures.NOW, DomainFixtures.NOW);
        assertTrue(builtIn.builtIn());
        assertTrue(!builtIn.enabled());
    }
}
