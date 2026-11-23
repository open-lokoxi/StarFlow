package com.starflow.infrastructure.persistence;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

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
        UUID submissionId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID tagId = UUID.randomUUID();
        EntryDraft draft = new EntryDraft(submissionId, BillType.INCOME, "12.30",
                "2026-11-19", "08:30:00", "校园午餐", categoryId, List.of(tagId), "CASH", "测试备注");

        new JsonEntryDraftStore(paths).save(draft);

        EntryDraft restored = new JsonEntryDraftStore(paths).load().orElseThrow();
        assertEquals(draft, restored);
        assertEquals(submissionId, restored.submissionId());
        assertEquals(categoryId, restored.categoryId());
        assertEquals(List.of(tagId), restored.tagIds());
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
        store.save(new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "1.00", "2026-11-19",
                "", "午餐", null, List.of(), "", ""));

        store.clear();

        assertFalse(Files.exists(paths.draftFile()));
        assertTrue(store.load().isEmpty());
    }

    @Test
    void savingAgainReplacesTheSingleDraftWithoutCreatingLedgerOrBackup() throws Exception {
        AppPaths paths = new AppPaths(directory);
        JsonEntryDraftStore store = new JsonEntryDraftStore(paths);
        EntryDraft original = new EntryDraft(UUID.randomUUID(), BillType.EXPENSE, "1.00", "2026-11-19",
                "", "旧输入", null, List.of(), "", "");
        EntryDraft updated = new EntryDraft(UUID.randomUUID(), BillType.INCOME, "2.00", "2026-11-20",
                "10:00:00", "新输入", null, List.of(), "CASH", "");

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
                "{\"submissionId\":null,\"type\":null,\"amount\":\"1.00\",\"date\":\"2026-11-19\","
                        + "\"time\":\"\",\"purpose\":\"餐饮\",\"categoryId\":null,"
                        + "\"tagIds\":[],\"paymentMethod\":\"\",\"note\":\"\"}",
                StandardCharsets.UTF_8);

        StorageException exception = assertThrows(StorageException.class,
                () -> new JsonEntryDraftStore(paths).load());

        assertEquals(StorageException.StorageFailure.INVALID_DATA, exception.failure());
        assertFalse(Files.exists(paths.dataFile()));
    }

    @Test
    void upgradesLegacyDraftWithStableSubmissionId() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(directory);
        Files.writeString(paths.draftFile(),
                "{\"type\":\"EXPENSE\",\"amount\":\"1.00\",\"date\":\"2026-11-19\","
                        + "\"time\":\"\",\"purpose\":\"餐饮\",\"paymentMethod\":\"\",\"note\":\"\"}",
                StandardCharsets.UTF_8);

        EntryDraft upgraded = new JsonEntryDraftStore(paths).load().orElseThrow();
        EntryDraft reloaded = new JsonEntryDraftStore(paths).load().orElseThrow();

        assertEquals(upgraded.submissionId(), reloaded.submissionId());
        assertEquals(null, upgraded.categoryId());
        assertTrue(upgraded.tagIds().isEmpty());
    }
}
