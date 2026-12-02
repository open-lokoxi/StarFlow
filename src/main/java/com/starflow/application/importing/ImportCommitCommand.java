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
        Objects.requireNonNull(fileInfo, "fileInfo");
        finalRows = List.copyOf(Objects.requireNonNull(finalRows, "finalRows"));
    }
}
