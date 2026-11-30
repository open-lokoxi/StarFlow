package com.starflow.ui.navigation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavigationServiceTest {

    @Test
    void startsOnEntryAndHasNoReturnContext() {
        NavigationService navigation = new NavigationService();

        assertEquals(PageId.ENTRY, navigation.currentPage());
        assertTrue(navigation.currentReturnContext().isEmpty());
        assertFalse(navigation.canGoBack());
    }

    @Test
    void opensSecondaryPageAndRestoresReturnContext() {
        NavigationService navigation = new NavigationService();
        ReturnContext<String> context = new ReturnContext<>(PageId.ENTRY, "draft-form-state");

        navigation.openSecondary(PageId.ENTRY_SETTINGS, context);

        assertEquals(PageId.ENTRY_SETTINGS, navigation.currentPage());
        assertSame(context, navigation.currentReturnContext().orElseThrow());
        assertTrue(navigation.canGoBack());

        ReturnContext<?> restored = navigation.goBack().orElseThrow();

        assertEquals(PageId.ENTRY, navigation.currentPage());
        assertSame(context, restored);
        assertFalse(navigation.canGoBack());
    }

    @Test
    void primaryNavigationClearsPendingReturnContext() {
        NavigationService navigation = new NavigationService();
        navigation.openSecondary(PageId.ENTRY_SETTINGS,
                new ReturnContext<>(PageId.ENTRY, "form"));

        navigation.openPrimary(PageId.BILLS);

        assertEquals(PageId.BILLS, navigation.currentPage());
        assertFalse(navigation.canGoBack());
        assertTrue(navigation.currentReturnContext().isEmpty());
    }

    @Test
    void backWithoutContextKeepsCurrentPage() {
        NavigationService navigation = new NavigationService();
        navigation.openPrimary(PageId.IMPORT);

        assertTrue(navigation.goBack().isEmpty());
        assertEquals(PageId.IMPORT, navigation.currentPage());
    }

    @Test
    void primaryNavigationRejectsSecondaryPage() {
        NavigationService navigation = new NavigationService();

        assertThrows(IllegalArgumentException.class,
                () -> navigation.openPrimary(PageId.ENTRY_SETTINGS));
        assertEquals(PageId.ENTRY, navigation.currentPage());
    }

    @Test
    void secondaryNavigationRejectsPrimaryPage() {
        NavigationService navigation = new NavigationService();

        assertThrows(IllegalArgumentException.class,
                () -> navigation.openSecondary(PageId.BILLS,
                        new ReturnContext<>(PageId.ENTRY, "invalid")));
        assertEquals(PageId.ENTRY, navigation.currentPage());
    }

    @Test
    void secondaryNavigationRequiresContextForCurrentPage() {
        NavigationService navigation = new NavigationService();

        assertThrows(IllegalArgumentException.class,
                () -> navigation.openSecondary(PageId.ENTRY_SETTINGS,
                        new ReturnContext<>(PageId.BILLS, "wrong-origin")));
        assertEquals(PageId.ENTRY, navigation.currentPage());
    }

    @Test
    void pageIdsMarkOnlyEntrySettingsAsSecondary() {
        assertTrue(PageId.ENTRY.isPrimaryNavigation());
        assertFalse(PageId.ENTRY_SETTINGS.isPrimaryNavigation());
        assertTrue(PageId.BILLS.isPrimaryNavigation());
        assertTrue(PageId.IMPORT.isPrimaryNavigation());
    }
}
