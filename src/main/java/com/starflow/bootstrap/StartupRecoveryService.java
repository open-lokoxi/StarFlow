package com.starflow.bootstrap;

import com.starflow.application.result.Result;

public interface StartupRecoveryService {
    StartupDiagnosis diagnoseAndBoot(AppPaths paths);

    Result<AppContext> recoverFromBackup(AppPaths paths);

    Result<AppContext> archiveAndInitializeFresh(AppPaths paths);

    void abortAndReleaseLock();
}
