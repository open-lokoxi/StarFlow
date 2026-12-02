package com.starflow.application.importing;

import java.nio.file.Path;
import java.util.Objects;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.validation.DomainChecks;

public record ImportFileInfo(
        Path sourcePath,
        String fileName,
        long fileSizeBytes,
        BillSource platform,
        ImportFileType fileType) {
    public ImportFileInfo {
        Objects.requireNonNull(sourcePath, "sourcePath");
        if (!sourcePath.isAbsolute()) {
            throw new IllegalArgumentException("sourcePath 必须为绝对路径。");
        }
        fileName = DomainChecks.requirePathFreeFileName(fileName, "fileName");
        if (fileSizeBytes < 0) {
            throw new IllegalArgumentException("fileSizeBytes 不能为负数。");
        }
        Objects.requireNonNull(platform, "platform");
        if (platform == BillSource.MANUAL) {
            throw new IllegalArgumentException("platform 不能为 MANUAL。");
        }
        Objects.requireNonNull(fileType, "fileType");
    }
}
