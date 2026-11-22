package com.starflow.infrastructure.persistence;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.entry.EntryService;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.BillType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonEntryDraftStoreTest {
    @TempDir
    Path directory;

    @Test
    void persistsDraftAcrossStoreInstances() {
        AppPaths paths = new AppPaths(directory);
        EntryService.EntryDraft draft = new EntryService.EntryDraft(BillType.INCOME, "12.30",
                "2026-11-19", "08:30:00", "校园午餐", "CASH", "测试备注");

        new JsonEntryDraftStore(paths).save(draft);

        EntryService.EntryDraft restored = new JsonEntryDraftStore(paths).load();
        assertEquals(draft, restored);
        assertTrue(Files.exists(paths.draftFile()));
        assertFalse(Files.exists(paths.dataFile()));
        assertFalse(Files.exists(directory.resolve("draft.json.tmp")));
    }

    @Test
    void returnsNullWhenDraftDoesNotExist() {
        assertNull(new JsonEntryDraftStore(new AppPaths(directory)).load());
    }

    @Test
    void clearRemovesDraftFile() {
        AppPaths paths = new AppPaths(directory);
        JsonEntryDraftStore store = new JsonEntryDraftStore(paths);
        store.save(new EntryService.EntryDraft(BillType.EXPENSE, "1.00", "2026-11-19",
                "", "午餐", "", ""));

        store.clear();

        assertFalse(Files.exists(paths.draftFile()));
        assertNull(store.load());
    }

    @Test
    void rejectsCorruptDraftWithoutTouchingLedger() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(directory);
        Files.writeString(paths.draftFile(), "{broken", StandardCharsets.UTF_8);

        StorageException exception = assertThrows(StorageException.class,
                () -> new JsonEntryDraftStore(paths).load());

        assertEquals(StorageException.StorageFailure.INVALID_DATA, exception.failure());
        assertFalse(Files.exists(paths.dataFile()));
    }
}
