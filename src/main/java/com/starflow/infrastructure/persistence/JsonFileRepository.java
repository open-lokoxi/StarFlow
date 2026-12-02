package com.starflow.infrastructure.persistence;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.JsonCodec;
import com.starflow.application.persistence.StorageException;
import com.starflow.bootstrap.AppPaths;
import com.starflow.domain.model.AppData;

public final class JsonFileRepository implements DataRepository {
    private static final String RECOVERY_DIRECTORY = "recovery";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BACKUP_TEMP_NAME = "data.json.bak.tmp";
    private static final String MAIN_TEMP_NAME = "data.json.tmp";

    private final AppPaths paths;
    private final JsonCodec codec;
    private final FileOperations fileOperations;
    private final Clock clock;

    public JsonFileRepository(AppPaths paths, JsonCodec codec, Clock clock) {
        this(paths, codec, clock, new NioFileOperations());
    }

    JsonFileRepository(AppPaths paths, JsonCodec codec, Clock clock, FileOperations fileOperations) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.codec = Objects.requireNonNull(codec, "codec");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.fileOperations = Objects.requireNonNull(fileOperations, "fileOperations");
    }

    @Override
    public LoadResult load() {
        Path main = paths.dataFile();
        if (!fileOperations.exists(main)) {
            return LoadResult.missing();
        }
        String json;
        try {
            json = fileOperations.readString(main);
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法读取主账本文件。", exception);
        }
        try {
            AppData data = decode(json);
            return new LoadResult(data, LoadResult.Source.MAIN);
        } catch (RuntimeException exception) {
            boolean backupExists = fileOperations.exists(paths.backupFile());
            if (hasUnsupportedVersion(json)) {
                throw new StorageException(StorageException.StorageFailure.UNSUPPORTED_VERSION,
                        false, "账本结构版本高于当前程序支持版本。", exception);
            }
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    backupExists, "主账本文件无效。", exception);
        }
    }

    /** 在恢复弹窗展示前读取并校验备份时间，不改变任何文件。 */
    public java.time.LocalDateTime backupSavedAt() {
        Path backup = paths.backupFile();
        if (!fileOperations.exists(backup)) {
            throw new StorageException(StorageException.StorageFailure.RECOVERY_NOT_AVAILABLE,
                    "没有可用的备份文件。");
        }
        try {
            return decode(fileOperations.readString(backup)).savedAt();
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法读取备份账本文件。", exception);
        } catch (RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    false, "备份账本文件无效。", exception);
        }
    }

    @Override
    public LoadResult recoverBackup() {
        Path backup = paths.backupFile();
        if (!fileOperations.exists(backup)) {
            throw new StorageException(StorageException.StorageFailure.RECOVERY_NOT_AVAILABLE,
                    "没有可用的备份文件。");
        }

        AppData backupData;
        String backupJson;
        try {
            backupJson = fileOperations.readString(backup);
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.READ_FAILED,
                    "无法读取备份账本文件。", exception);
        }
        try {
            backupData = decode(backupJson);
        } catch (RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    false, "备份账本文件无效。", exception);
        }

        Path main = paths.dataFile();
        if (fileOperations.exists(main)) {
            String archiveName = "data.json.corrupt-"
                    + LocalDateTime.now(clock).format(java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss"))
                    + ".json";
            Path archive = paths.dataDirectory().resolve(RECOVERY_DIRECTORY).resolve(archiveName);
            try {
                fileOperations.createDirectories(archive.getParent());
                fileOperations.copy(main, archive);
            } catch (IOException exception) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "无法归档损坏的主文件，未执行恢复。", exception);
            }
        }

        String encoded;
        try {
            encoded = codec.serialize(backupData);
        } catch (RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    "无法重新编码备份账本。", exception);
        }

        Path mainTemp = paths.dataDirectory().resolve(MAIN_TEMP_NAME);
        try {
            deleteIfExists(mainTemp);
            fileOperations.writeString(mainTemp, encoded);
            decode(fileOperations.readString(mainTemp));
            atomicReplace(mainTemp, main);
        } catch (IOException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "无法恢复主账本文件。", exception);
        } finally {
            try {
                deleteIfExists(mainTemp);
            } catch (IOException ignored) {
                // 恢复结果已由 atomicReplace 决定，清理失败留给下次启动诊断。
            }
        }
        return new LoadResult(backupData, LoadResult.Source.BACKUP);
    }

    @Override
    public SaveResult saveSnapshot(AppData candidate) {
        Objects.requireNonNull(candidate, "candidate");
        try {
            new com.starflow.domain.model.AppSnapshot(0, candidate, clock);
        } catch (RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.INVALID_DATA,
                    "候选账本校验失败，未写入文件。", exception);
        }

        Path main = paths.dataFile();
        Path backup = paths.backupFile();
        Path mainTemp = paths.dataDirectory().resolve(MAIN_TEMP_NAME);
        Path backupTemp = paths.dataDirectory().resolve(BACKUP_TEMP_NAME);
        String json;
        try {
            json = codec.serialize(candidate);
        } catch (RuntimeException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "候选账本无法编码，未写入文件。", exception);
        }

        try {
            fileOperations.createDirectories(paths.dataDirectory());
            deleteIfExists(mainTemp);
            fileOperations.writeString(mainTemp, json);
            AppData verified = decode(fileOperations.readString(mainTemp));
            if (!candidate.equals(verified)) {
                throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                        "临时账本回读结果与候选不一致。");
            }

            if (fileOperations.exists(main)) {
                deleteIfExists(backupTemp);
                fileOperations.copy(main, backupTemp);
                AppData backupVerified = decode(fileOperations.readString(backupTemp));
                if (!backupVerified.equals(decode(fileOperations.readString(main)))) {
                    throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                            "备份临时文件回读结果与旧主文件不一致。");
                }
                atomicReplace(backupTemp, backup);
            }

            atomicReplace(mainTemp, main);
            return SaveResult.success();
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof StorageException storageException) {
                throw storageException;
            }
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "保存账本失败，旧主文件保持不变。", exception);
        } finally {
            try {
                deleteIfExists(mainTemp);
                deleteIfExists(backupTemp);
            } catch (IOException ignored) {
                // 清理失败不能掩盖已经发生的提交结果；残留文件由启动恢复诊断处理。
            }
        }
    }

    private AppData decode(String json) {
        return codec.deserialize(json);
    }

    private static boolean hasUnsupportedVersion(String json) {
        try {
            JsonNode root = JSON.readTree(new StringReader(json));
            JsonNode version = root.get("schemaVersion");
            return version != null && version.isIntegralNumber()
                    && version.intValue() > AppData.CURRENT_SCHEMA_VERSION;
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    private void atomicReplace(Path source, Path target) throws IOException {
        try {
            fileOperations.atomicMove(source, target);
        } catch (AtomicMoveNotSupportedException exception) {
            throw new StorageException(StorageException.StorageFailure.WRITE_FAILED,
                    "文件系统不支持原子替换，已保留原文件。", exception);
        }
    }

    private void deleteIfExists(Path path) throws IOException {
        if (fileOperations.exists(path)) {
            fileOperations.delete(path);
        }
    }

    interface FileOperations {
        boolean exists(Path path);

        String readString(Path path) throws IOException;

        void writeString(Path path, String content) throws IOException;

        void copy(Path source, Path target) throws IOException;

        void atomicMove(Path source, Path target) throws IOException;

        void delete(Path path) throws IOException;

        void createDirectories(Path path) throws IOException;
    }

    private static final class NioFileOperations implements FileOperations {
        @Override
        public boolean exists(Path path) {
            return Files.exists(path);
        }

        @Override
        public String readString(Path path) throws IOException {
            return Files.readString(path, StandardCharsets.UTF_8);
        }

        @Override
        public void writeString(Path path, String content) throws IOException {
            Files.writeString(path, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        }

        @Override
        public void copy(Path source, Path target) throws IOException {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }

        @Override
        public void atomicMove(Path source, Path target) throws IOException {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        }

        @Override
        public void delete(Path path) throws IOException {
            Files.delete(path);
        }

        @Override
        public void createDirectories(Path path) throws IOException {
            Files.createDirectories(path);
        }
    }
}