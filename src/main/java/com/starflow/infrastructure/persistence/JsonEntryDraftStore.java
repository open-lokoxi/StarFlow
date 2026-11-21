package com.starflow.infrastructure.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.entry.EntryService;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;

/**
 * 独立 JSON 草稿文件；不参与账本快照，也不读写 data.json。
 */
public final class JsonEntryDraftStore implements EntryDraftStore {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();
    private static final String TEMP_FILE_NAME = "draft.json.tmp";

    private final AppPaths paths;

    public JsonEntryDraftStore(AppPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths");
    }

    @Override
    public EntryService.EntryDraft load() {
        Path file = paths.draftFile();
        if (!Files.exists(file)) {
            return null;
        }
        String json;
        try {
            json = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法读取草稿文件。", exception);
        }
        try {
            EntryDraftJson value = JSON.readValue(json, EntryDraftJson.class);
            return new EntryService.EntryDraft(value.type(), value.amount(), value.date(),
                    value.time(), value.purpose(), value.paymentMethod(), value.note());
        } catch (JsonProcessingException | RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    "草稿文件无效。", exception);
        }
    }

    @Override
    public void save(EntryService.EntryDraft draft) {
        Objects.requireNonNull(draft, "draft");
        String json;
        try {
            json = JSON.writeValueAsString(new EntryDraftJson(draft.type(), draft.amount(),
                    draft.date(), draft.time(), draft.purpose(), draft.paymentMethod(), draft.note()));
        } catch (JsonProcessingException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "草稿无法编码为 JSON。", exception);
        }

        Path directory = paths.dataDirectory();
        Path temp = directory.resolve(TEMP_FILE_NAME);
        Path file = paths.draftFile();
        try {
            Files.createDirectories(directory);
            Files.writeString(temp, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "文件系统不支持原子替换，草稿未写入。", exception);
            }
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "保存草稿失败。", exception);
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // 清理失败不掩盖已经发生的写入结果。
            }
        }
    }

    @Override
    public void clear() {
        try {
            Files.deleteIfExists(paths.draftFile());
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "删除草稿文件失败。", exception);
        }
    }

    private record EntryDraftJson(
            com.starflow.domain.enums.BillType type,
            String amount,
            String date,
            String time,
            String purpose,
            String paymentMethod,
            String note) {
    }
}
