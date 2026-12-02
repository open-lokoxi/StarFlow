package com.starflow.application.importing;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public record ParsedCsvPreview(
        ImportFileInfo fileInfo,
        List<String> headers,
        int totalDataRows,
        List<List<String>> sampleRows,
        ImportColumnMapping detectedMapping,
        Map<String, Boolean> autoRecognizedFlags) {
    public ParsedCsvPreview {
        Objects.requireNonNull(fileInfo, "fileInfo");
        headers = List.copyOf(Objects.requireNonNull(headers, "headers"));
        if (totalDataRows < 0) {
            throw new IllegalArgumentException("totalDataRows 不能为负数。");
        }
        sampleRows = sampleRows == null ? List.of() : sampleRows.stream().map(List::copyOf).toList();
        Objects.requireNonNull(detectedMapping, "detectedMapping");
        autoRecognizedFlags = Map.copyOf(Objects.requireNonNull(autoRecognizedFlags, "autoRecognizedFlags"));
    }
}
