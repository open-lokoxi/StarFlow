package com.starflow.bootstrap;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarFlowApplicationG1Test {
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-02T01:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void wiresContractsAndBackgroundExecutor() throws Exception {
        AppContext context = StarFlowApplication.start(new AppPaths(tempDir), CLOCK);
        assertNotNull(context.queryService());
        assertNotNull(context.statisticsService());
        assertNotNull(context.importService());
        assertNotNull(context.uiPreferencesStore());
        assertNotNull(context.aiCategoryAdvisor());
        assertInstanceOf(com.starflow.infrastructure.importer.CsvImportService.class,
                context.importService());
        assertTrue(context.backgroundTaskExecutor().awaitWritesAndShutdown(
                java.time.Duration.ofSeconds(5)));
    }
}
