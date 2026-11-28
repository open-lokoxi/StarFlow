package com.starflow.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AppPathsTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void resolvesDefaultWithoutCreatingLedger() {
        AppPaths paths = AppPaths.fromArguments(new String[0],
                Map.of("LOCALAPPDATA", temporaryDirectory.toString()));

        Path expectedDirectory = temporaryDirectory.resolve("StarFlow");
        assertEquals(expectedDirectory, paths.dataDirectory());
        assertEquals(expectedDirectory.resolve("data.json"), paths.dataFile());
        assertEquals(expectedDirectory.resolve("data.json.bak"), paths.backupFile());
        assertEquals(expectedDirectory.resolve("data.json.tmp"), paths.mainTempFile());
        assertEquals(expectedDirectory.resolve("data.json.bak.tmp"), paths.backupTempFile());
        assertEquals(expectedDirectory.resolve("app.lock"), paths.lockFile());
        assertEquals(expectedDirectory.resolve("draft.json"), paths.draftFile());
        assertEquals(expectedDirectory.resolve("recovery"), paths.recoveryDirectory());
        assertFalse(Files.exists(expectedDirectory));
    }

    @Test
    void overrideWorksWithoutLocalAppDataAndPreservesSpaces() {
        Path override = temporaryDirectory.resolve("演示 账本");
        AppPaths paths = AppPaths.fromArguments(new String[]{"--data-dir=" + override}, Map.of());

        assertEquals(override, paths.dataDirectory());
        assertFalse(Files.exists(override));
    }

    @Test
    void normalizesExplicitPath() {
        Path override = temporaryDirectory.resolve("unused").resolve("..").resolve("ledger");
        assertEquals(temporaryDirectory.resolve("ledger"),
                AppPaths.fromArguments(new String[]{"--data-dir=" + override}, Map.of()).dataDirectory());
    }

    @Test
    void rejectsMissingEnvironmentWithoutFallingBackToWorkingDirectory() {
        assertThrows(IllegalArgumentException.class,
                () -> AppPaths.fromArguments(new String[0], Map.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "relative-appdata"})
    void rejectsInvalidEnvironment(String localAppData) {
        assertThrows(IllegalArgumentException.class,
                () -> AppPaths.fromArguments(new String[0], Map.of("LOCALAPPDATA", localAppData)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"--unknown", "--data-dir", "--data-dir=", "--data-dir= ", "--data-dir=relative-ledger"})
    void rejectsInvalidArgument(String argument) {
        assertThrows(IllegalArgumentException.class,
                () -> AppPaths.fromArguments(new String[]{argument}, Map.of()));
    }

    @Test
    void rejectsRepeatedOverride() {
        String argument = "--data-dir=" + temporaryDirectory;
        assertThrows(IllegalArgumentException.class,
                () -> AppPaths.fromArguments(new String[]{argument, argument}, Map.of()));
    }
}
