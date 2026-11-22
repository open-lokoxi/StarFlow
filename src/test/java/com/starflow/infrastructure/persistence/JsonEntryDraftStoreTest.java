package com.starflow.infrastructure.persistence;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.entry.EntryDraft;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.BillType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonEntryDraftStoreTest {
    @TempDir
    Path directory;

    @Test
    void persistsDraftAcrossStoreInstances() throws Exception {
        AppPaths paths = new AppPaths(directory);
        EntryDraft draft = new EntryDraft(BillType.INCOME, "12.30",
                "2026-11-19", "08:30:00", "校园午餐", "CASH", "测试备注");

        new JsonEntryDraftStore(paths).save(draft);

        EntryDraft restored = new JsonEntryDraftStore(paths).load().orElseThrow();
        assertEquals(draft, restored);
        assertTrue(Files.exists(paths.draftFile()));
        assertFalse(Files.exists(paths.dataFile()));
        try (var files = Files.list(directory)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    void returnsEmptyWhenDraftDoesNotExist() {
        assertTrue(new JsonEntryDraftStore(new AppPaths(directory)).load().isEmpty());
    }

    @Test
    void clearRemovesDraftFile() {
        AppPaths paths = new AppPaths(directory);
        JsonEntryDraftStore store = new JsonEntryDraftStore(paths);
        store.save(new EntryDraft(BillType.EXPENSE, "1.00", "2026-11-19",
                "", "午餐", "", ""));

        store.clear();

        assertFalse(Files.exists(paths.draftFile()));
        assertTrue(store.load().isEmpty());
    }

    @Test
    void savingAgainReplacesTheSingleDraftWithoutCreatingLedgerOrBackup() throws Exception {
        AppPaths paths = new AppPaths(directory);
        JsonEntryDraftStore store = new JsonEntryDraftStore(paths);
        EntryDraft original = new EntryDraft(BillType.EXPENSE, "1.00", "2026-11-19",
                "", "旧输入", "", "");
        EntryDraft updated = new EntryDraft(BillType.INCOME, "2.00", "2026-11-20",
                "10:00:00", "新输入", "CASH", "");

        store.save(original);
        store.save(updated);

        assertEquals(updated, store.load().orElseThrow());
        assertTrue(Files.exists(paths.draftFile()));
        assertFalse(Files.exists(paths.dataFile()));
        assertFalse(Files.exists(paths.backupFile()));
        try (var files = Files.list(directory)) {
            assertEquals(0, files.filter(path -> path.getFileName().toString()
                    .startsWith("draft-") && path.getFileName().toString().endsWith(".tmp")).count());
        }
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

    @Test
    void rejectsDraftWithMissingOrNullRequiredFields() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(directory);
        Files.writeString(paths.draftFile(),
                "{\"type\":null,\"amount\":\"1.00\",\"date\":\"2026-11-19\","
                        + "\"time\":\"\",\"purpose\":\"餐饮\",\"paymentMethod\":\"\"}",
                StandardCharsets.UTF_8);

        StorageException exception = assertThrows(StorageException.class,
                () -> new JsonEntryDraftStore(paths).load());

        assertEquals(StorageException.StorageFailure.INVALID_DATA, exception.failure());
        assertFalse(Files.exists(paths.dataFile()));
    }
}
