package com.starflow.application.importing;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record ImportSession(
        UUID sessionId,
        long baseRevision,
        ImportFileInfo fileInfo,
        ImportColumnMapping mapping,
        boolean aiRequested,
        boolean aiEffective,
        String aiFallbackReason,
        List<ImportRowDraft> rows,
        ImportSessionSummary summary) {
    public ImportSession {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(fileInfo, "fileInfo");
        Objects.requireNonNull(mapping, "mapping");
        aiFallbackReason = aiFallbackReason == null ? "" : aiFallbackReason;
        rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        Objects.requireNonNull(summary, "summary");
    }
}
