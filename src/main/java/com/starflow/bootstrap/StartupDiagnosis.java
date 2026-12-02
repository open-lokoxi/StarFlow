package com.starflow.bootstrap;

import java.nio.file.Path;
import java.time.LocalDateTime;

public sealed interface StartupDiagnosis {
    record Ready(AppContext context) implements StartupDiagnosis {}

    record BackupRecoverable(Path mainFile, Path backupFile,
                             LocalDateTime backupSavedAt, String reason) implements StartupDiagnosis {}

    record CorruptedUnrecoverable(String reason, Path dataDir) implements StartupDiagnosis {}

    record UnsupportedVersion(int foundVersion, int supportedVersion) implements StartupDiagnosis {}

    record InstanceLocked(Path lockFile) implements StartupDiagnosis {}
}
