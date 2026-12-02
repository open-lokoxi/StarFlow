package com.starflow.application.importing;

import java.nio.file.Path;

import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.model.AppSnapshot;

public interface ImportService {
    Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform);

    Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                       ImportColumnMapping confirmedMapping, boolean aiEnabled);

    ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit);

    ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                     ImportBatchDecisionCommand decision);

    Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command);
}
