package com.starflow.application.importing;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.CommitSuccess;
import com.starflow.application.commit.CommandRejectedException;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.ImportStatus;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.validation.Money;

/**
 * G6 的 A 侧原子提交实现：仅把已验证的 ImportRowDraft 转为账单与批次，
 * 在单次 CommitCoordinator 事务内写入，不承担 CSV 解析和导入页交互。
 */
public final class DefaultImportCommitService implements ImportService {
    private static final DateTimeFormatter STRICT_TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private final CommitCoordinator coordinator;
    private final Clock clock;

    public DefaultImportCommitService(CommitCoordinator coordinator, Clock clock) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Result<ParsedCsvPreview> inspectFile(java.nio.file.Path filePath, BillSource platform) {
        return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "CSV 解析由成员 C 的导入服务实现。");
    }

    @Override
    public Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                              ImportColumnMapping confirmedMapping, boolean aiEnabled) {
        return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "导入预览由成员 C 的导入服务实现。");
    }

    @Override
    public ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit) {
        throw new UnsupportedOperationException("导入预览由成员 C 的导入服务实现。");
    }

    @Override
    public ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                            ImportBatchDecisionCommand decision) {
        throw new UnsupportedOperationException("导入预览由成员 C 的导入服务实现。");
    }

    @Override
    public Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command) {
        Objects.requireNonNull(command, "command");
        try {
            Preflight preflight = preflight(command);
            AtomicReference<ImportResult> committedResult = new AtomicReference<>();
            Result<CommitSuccess> committed = coordinator.commit(snapshot -> {
                if (snapshot.revision() != command.baseRevision()) {
                    throw CommandRejectedException.of(ErrorCode.IMPORT_PREVIEW_STALE,
                            "账本已更新，请重新预览导入内容后再提交。");
                }
                return buildCandidate(snapshot, command, preflight, committedResult);
            });
            if (committed instanceof Result.Failure<CommitSuccess> failure) {
                return copyFailure(failure);
            }
            CommitSuccess success = ((Result.Success<CommitSuccess>) committed).value();
            return new Result.Success<>(CommandSuccess.committed(committedResult.get(),
                    success.newRevision(), success.notificationFailures()));
        } catch (CommandRejectedException exception) {
            return new Result.Failure<>(exception.code(), exception.getMessage(),
                    exception.fieldErrors(), null, null, exception);
        } catch (RuntimeException exception) {
            return new Result.Failure<>(ErrorCode.VALIDATION_ERROR,
                    "导入提交校验失败，请重新预览后重试。", List.of(), null, null, exception);
        }
    }

    private Preflight preflight(ImportCommitCommand command) {
        if (command.finalRows().isEmpty()) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                    "没有可导入记录。");
        }
        List<ImportRowDraft> selected = command.finalRows().stream().filter(ImportRowDraft::selected).toList();
        List<ImportRowDraft> validSelected = selected.stream().filter(row -> !row.invalid()).toList();
        if (validSelected.isEmpty()) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                    "没有可导入记录。");
        }
        int invalidRows = (int) command.finalRows().stream().filter(ImportRowDraft::invalid).count();
        int skippedRows = command.finalRows().size() - validSelected.size() - invalidRows;
        int acceptedRows = validSelected.size();
        int duplicateRetained = (int) validSelected.stream().filter(ImportRowDraft::duplicate).count();
        int duplicateSkipped = (int) command.finalRows().stream()
                .filter(row -> row.duplicate() && !row.selected() && !row.invalid()).count();
        LocalDate latest = validSelected.stream().map(DefaultImportCommitService::parseDate)
                .map(value -> value.occurredAt().toLocalDate()).max(LocalDate::compareTo).orElse(null);
        return new Preflight(acceptedRows, invalidRows, skippedRows, duplicateRetained,
                duplicateSkipped, latest);
    }

    private AppData buildCandidate(AppSnapshot snapshot, ImportCommitCommand command, Preflight preflight,
                                   AtomicReference<ImportResult> committedResult) {
        validateRows(snapshot, command, preflight);
        List<ImportRowDraft> validSelected = command.finalRows().stream()
                .filter(row -> row.selected() && !row.invalid()).toList();
        int totalRows = command.finalRows().size();
        UUID batchId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        List<Bill> bills = new ArrayList<>(snapshot.data().bills());
        for (ImportRowDraft row : validSelected) {
            ParsedDate parsedDate = parseDate(row);
            bills.add(new Bill(UUID.randomUUID(), UUID.randomUUID(), row.parsedAmountCent(), row.type(),
                    parsedDate.occurredAt(), parsedDate.precision(), row.purpose().strip(),
                    row.selectedCategoryId(), List.of(), row.paymentMethod(), row.note(),
                    command.fileInfo().platform(), batchId, null, now, now));
        }
        ImportBatch batch = new ImportBatch(batchId, command.fileInfo().platform(),
                command.fileInfo().fileName(), com.starflow.domain.enums.ImportFileType.CSV, now,
                totalRows, preflight.acceptedRows(), preflight.duplicateRetained()
                        + preflight.duplicateSkipped(), preflight.invalidRows(), preflight.skippedRows(),
                preflight.invalidRows() == 0 && preflight.skippedRows() == 0
                        ? ImportStatus.SUCCESS : ImportStatus.PARTIAL);
        committedResult.set(new ImportResult(batch, preflight.duplicateRetained(),
                preflight.duplicateSkipped(), preflight.latestOccurredDate()));
        AppData data = snapshot.data();
        List<ImportBatch> batches = new ArrayList<>(data.importBatches());
        batches.add(batch);
        return new AppData(data.schemaVersion(), data.savedAt(), List.copyOf(bills), data.categories(),
                data.tags(), List.copyOf(batches), data.settings());
    }

    private void validateRows(AppSnapshot snapshot, ImportCommitCommand command, Preflight preflight) {
        Set<String> rowIds = new HashSet<>();
        for (ImportRowDraft row : command.finalRows()) {
            if (!rowIds.add(row.rowId())) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                        "导入行 ID 不能重复。");
            }
            if (row.invalid() && row.selected()) {
                throw CommandRejectedException.field(ErrorCode.IMPORT_PREVIEW_STALE, "finalRows",
                        "无效行不能选中提交，请重新处理。");
            }
            if (!row.invalid() && row.selected()) {
                if (row.type() == null || row.selectedCategoryId() == null
                        || row.parsedAmountCent() <= 0 || row.purpose().isBlank()) {
                    throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                            "第 " + row.rowNumber() + " 行缺少必填字段。");
                }
                Category category = snapshot.categoriesById().get(row.selectedCategoryId());
                if (category == null || !category.enabled() || !category.scope().supports(row.type())) {
                    throw CommandRejectedException.field(ErrorCode.IMPORT_PREVIEW_STALE, "finalRows",
                            "第 " + row.rowNumber() + " 行的分类已失效，请重新预览。");
                }
            }
            if (row.decisionState() != ImportDecisionState.RESOLVED && !row.invalid()) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                        "第 " + row.rowNumber() + " 行尚未解决分类决策。");
            }
        }
    }

    private static ParsedDate parseDate(ImportRowDraft row) {
        LocalDate date;
        try {
            date = LocalDate.parse(row.dateText().strip());
        } catch (DateTimeParseException exception) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                    "第 " + row.rowNumber() + " 行日期格式无效。");
        }
        String timeText = row.timeText().strip();
        if (timeText.isEmpty()) {
            return new ParsedDate(date.atStartOfDay(), TimePrecision.DATE);
        }
        try {
            LocalTime time = LocalTime.parse(timeText, STRICT_TIME);
            return new ParsedDate(date.atTime(time), TimePrecision.SECOND);
        } catch (DateTimeParseException exception) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "finalRows",
                    "第 " + row.rowNumber() + " 行时间格式无效。");
        }
    }

    private static <T> Result.Failure<CommandSuccess<ImportResult>> copyFailure(
            Result.Failure<CommitSuccess> failure) {
        return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                failure.sourceRow(), failure.path(), failure.technicalCause());
    }

    private record ParsedDate(LocalDateTime occurredAt, TimePrecision precision) {
    }

    private static final class Preflight {
        private final int acceptedRows;
        private final int invalidRows;
        private final int skippedRows;
        private final int duplicateRetained;
        private final int duplicateSkipped;
        private final LocalDate latestOccurredDate;

        private Preflight(int acceptedRows, int invalidRows, int skippedRows, int duplicateRetained,
                          int duplicateSkipped, LocalDate latestOccurredDate) {
            this.acceptedRows = acceptedRows;
            this.invalidRows = invalidRows;
            this.skippedRows = skippedRows;
            this.duplicateRetained = duplicateRetained;
            this.duplicateSkipped = duplicateSkipped;
            this.latestOccurredDate = latestOccurredDate;
        }

        private int acceptedRows() { return acceptedRows; }
        private int invalidRows() { return invalidRows; }
        private int skippedRows() { return skippedRows; }
        private int duplicateRetained() { return duplicateRetained; }
        private int duplicateSkipped() { return duplicateSkipped; }
        private LocalDate latestOccurredDate() { return latestOccurredDate; }
    }
}
