package com.starflow.application.importing;

import java.nio.file.Path;
import java.util.Objects;

import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.model.AppSnapshot;

/** G1 编译与装配占位；G6 由正式导入实现替换。 */
public final class StubImportService implements ImportService {
    @Override
    public Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform) {
        return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "导入将在 G6 阶段开放。");
    }

    @Override
    public Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                              ImportColumnMapping confirmedMapping, boolean aiEnabled) {
        return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "导入将在 G6 阶段开放。");
    }

    @Override
    public ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit) {
        throw new UnsupportedOperationException("导入将在 G6 阶段开放。");
    }

    @Override
    public ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                            ImportBatchDecisionCommand decision) {
        throw new UnsupportedOperationException("导入将在 G6 阶段开放。");
    }

    @Override
    public Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command) {
        return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "导入将在 G6 阶段开放。");
    }
}
