package com.starflow.application.importing;

public record ImportSessionSummary(
        int totalRows,
        int selectedValidRows,
        int conflictRows,
        int pendingRows,
        int duplicateRows,
        int invalidRows,
        int selectedInvalidRows,
        boolean canCommit,
        String commitBlockReason) {
}
