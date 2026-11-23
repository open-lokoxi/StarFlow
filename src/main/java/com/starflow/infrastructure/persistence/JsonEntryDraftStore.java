package com.starflow.infrastructure.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryDraftStore;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.enums.BillType;

/**
 * 独立 JSON 草稿文件；不参与账本快照，也不读写 data.json。
 */
public final class JsonEntryDraftStore implements EntryDraftStore {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();
    private final AppPaths paths;

    public JsonEntryDraftStore(AppPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths");
    }

    @Override
    public Optional<EntryDraft> load() {
        Path file = paths.draftFile();
        try {
            if (!Files.exists(file)) {
                if (Files.notExists(file)) {
                    return Optional.empty();
                }
                throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                        "无法确认草稿文件是否存在。");
            }
        } catch (SecurityException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法检查草稿文件状态。", exception);
        }
        String json;
        try {
            json = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法读取草稿文件。", exception);
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root = JSON.readTree(json);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("草稿根节点必须为对象。");
            }
            EntryDraft draft;
            if (root.has("submissionId")) {
                draft = JSON.treeToValue(root, EntryDraftJson.class).toEntryDraft();
            } else {
                // DEV-06 旧草稿没有 submissionId：生成一次并立即原子写回，保证后续重试稳定。
                draft = JSON.treeToValue(root, LegacyEntryDraftJson.class).toEntryDraft();
                save(draft);
            }
            return Optional.of(draft);
        } catch (JsonProcessingException | RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    "草稿文件无效。", exception);
        }
    }

    @Override
    public void save(EntryDraft draft) {
        Objects.requireNonNull(draft, "draft");
        String json;
        try {
            json = JSON.writeValueAsString(new EntryDraftJson(draft));
        } catch (JsonProcessingException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "草稿无法编码为 JSON。", exception);
        }

        Path directory = paths.dataDirectory();
        Path temp = null;
        Path file = paths.draftFile();
        StorageException writeFailure = null;
        try {
            Files.createDirectories(directory);
            temp = Files.createTempFile(directory, "draft-", ".tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            EntryDraftJson roundTrip = JSON.readValue(
                    Files.readString(temp, StandardCharsets.UTF_8), EntryDraftJson.class);
            if (!new EntryDraftJson(draft).equals(roundTrip)) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "草稿临时文件校验失败，旧草稿保持不变。");
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "文件系统不支持原子替换，草稿未写入。", exception);
            }
        } catch (StorageException exception) {
            writeFailure = exception;
            throw exception;
        } catch (IOException exception) {
            writeFailure = new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "保存草稿失败。", exception);
            throw writeFailure;
        } catch (SecurityException exception) {
            writeFailure = new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "无法访问草稿存储目录。", exception);
            throw writeFailure;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException | SecurityException exception) {
                    StorageException cleanupFailure = new StorageException(
                            StorageException.StorageFailure.WRITE_FAILED,
                            "清理草稿临时文件失败。", exception);
                    if (writeFailure != null) {
                        writeFailure.addSuppressed(cleanupFailure);
                    } else {
                        throw cleanupFailure;
                    }
                }
            }
        }
    }

    @Override
    public void clear() {
        try {
            Files.deleteIfExists(paths.draftFile());
        } catch (IOException | SecurityException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "删除草稿文件失败。", exception);
        }
    }

    private record EntryDraftJson(
            UUID submissionId,
            BillType type,
            String amount,
            String date,
            String time,
            String purpose,
            UUID categoryId,
            List<UUID> tagIds,
            String paymentMethod,
            String note) {

        private EntryDraftJson {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(date, "date");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(purpose, "purpose");
            Objects.requireNonNull(tagIds, "tagIds");
            Objects.requireNonNull(paymentMethod, "paymentMethod");
            Objects.requireNonNull(note, "note");
        }

        private EntryDraftJson(EntryDraft draft) {
            this(draft.submissionId(), draft.type(), draft.amount(), draft.date(), draft.time(),
                    draft.purpose(), draft.categoryId(), draft.tagIds(), draft.paymentMethod(),
                    draft.note());
        }

        private EntryDraft toEntryDraft() {
            Objects.requireNonNull(submissionId, "submissionId");
            Objects.requireNonNull(tagIds, "tagIds");
            return new EntryDraft(submissionId, type, amount, date, time, purpose, categoryId,
                    tagIds, paymentMethod, note);
        }
    }

    private record LegacyEntryDraftJson(
            BillType type,
            String amount,
            String date,
            String time,
            String purpose,
            String paymentMethod,
            String note) {

        private LegacyEntryDraftJson {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(date, "date");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(purpose, "purpose");
            Objects.requireNonNull(paymentMethod, "paymentMethod");
            Objects.requireNonNull(note, "note");
        }

        private EntryDraft toEntryDraft() {
            return new EntryDraft(UUID.randomUUID(), type, amount, date, time, purpose, null,
                    List.of(), paymentMethod, note);
        }
    }
}
