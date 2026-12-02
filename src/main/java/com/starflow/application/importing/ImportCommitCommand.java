package com.starflow.application.importing;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record ImportCommitCommand(
        UUID sessionId,
        long baseRevision,
        ImportFileInfo fileInfo,
        List<ImportRowDraft> finalRows) {
    public ImportCommitCommand {
        Objects.requireNonNull(sessionId, "sessionId");
        if (baseRevision < 0) {
            throw new IllegalArgumentException("baseRevision 不能为负数。");
        }
        Objects.requireNonNull(fileInfo, "fileInfo");
        finalRows = List.copyOf(Objects.requireNonNull(finalRows, "finalRows"));
    }
}
