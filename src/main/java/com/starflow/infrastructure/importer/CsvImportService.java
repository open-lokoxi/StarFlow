package com.starflow.infrastructure.importer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.starflow.application.importing.AiCategoryAdvisor;
import com.starflow.application.importing.ImportBatchDecisionCommand;
import com.starflow.application.importing.ImportBatchDecisionType;
import com.starflow.application.importing.ImportColumnMapping;
import com.starflow.application.importing.ImportCommitCommand;
import com.starflow.application.importing.ImportDecisionState;
import com.starflow.application.importing.ImportFileInfo;
import com.starflow.application.importing.ImportFileType;
import com.starflow.application.importing.ImportResult;
import com.starflow.application.importing.ImportRowDraft;
import com.starflow.application.importing.ImportRowEditCommand;
import com.starflow.application.importing.ImportService;
import com.starflow.application.importing.ImportSession;
import com.starflow.application.importing.ImportSessionSummary;
import com.starflow.application.importing.ParsedCsvPreview;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;

/**
 * CSV 导入适配：识别编码/表头、逐行解析与校验、疑似重复、分类决策与提交门禁。
 *
 * <p>职责边界（整改方案 §5.6 / §7.1）：本类只负责解析、映射、去重与预览状态，不写 {@code data.json}、
 * 不持有页面导航；原子提交委托给应用层的 {@code DefaultImportCommitService}，保证账单与批次在
 * 单次 {@code CommitCoordinator} 事务内写入。所有方法同步返回、无 Swing 依赖。
 *
 * <p>字段口径固定为第 5 章契约，本类不新增 DTO 字段。文档未覆盖、按项目现状判定的细节写在方法注释里：
 * 检测失败仍返回可人工映射的预览；无效行标为 {@code invalid} 而不是中止整批解析；疑似重复默认不勾选，
 * 但允许用户明确保留。
 */
public final class CsvImportService implements ImportService {
    private static final DateTimeFormatter DATE_TEXT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_TEXT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int SAMPLE_ROWS = 3;
    private static final int MAX_PURPOSE_CODE_POINTS = 100;
    private static final int MAX_NOTE_CODE_POINTS = 500;

    private final ImportService commitDelegate;
    private final Clock clock;
    private final AiCategoryAdvisor advisor;

    public CsvImportService(ImportService commitDelegate, Clock clock, AiCategoryAdvisor advisor) {
        this.commitDelegate = Objects.requireNonNull(commitDelegate, "commitDelegate");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.advisor = Objects.requireNonNull(advisor, "advisor");
    }

    @Override
    public Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform) {
        if (filePath == null) {
            return Result.Failure.of(ErrorCode.VALIDATION_ERROR, "请选择要导入的文件。");
        }
        if (platform == null || platform == BillSource.MANUAL) {
            return Result.Failure.of(ErrorCode.VALIDATION_ERROR, "请选择导入账单的来源平台。");
        }
        Path absolute = filePath.toAbsolutePath();
        if (!Files.isRegularFile(absolute) || !Files.isReadable(absolute)) {
            return Result.Failure.of(ErrorCode.STORAGE_READ_FAILED,
                    "文件不存在或无法读取：" + absolute.getFileName());
        }
        if (!isCsvFile(absolute.getFileName().toString())) {
            return Result.Failure.of(ErrorCode.UNSUPPORTED_FILE_TYPE,
                    "目前只支持 .csv 文件；Excel 文件请先在表格软件中另存为 CSV。");
        }
        try {
            if (looksLikeOfficeBinary(absolute)) {
                return Result.Failure.of(ErrorCode.UNSUPPORTED_FILE_TYPE,
                        "文件实际为 Excel/二进制格式，请另存为 CSV 后再导入。");
            }
            List<List<String>> records = CsvFileReader.readRecords(absolute);
            if (records.stream().allMatch(CsvHeaderDetector::isBlank)) {
                return Result.Failure.of(ErrorCode.UNSUPPORTED_FORMAT, "文件为空或没有可解析的表格内容。");
            }
            CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);
            List<Integer> dataIndexes = dataRowIndexes(records, header.headerIndex());
            List<List<String>> samples = new ArrayList<>();
            for (int index : dataIndexes.subList(0, Math.min(SAMPLE_ROWS, dataIndexes.size()))) {
                samples.add(List.copyOf(records.get(index)));
            }
            ImportFileInfo fileInfo = new ImportFileInfo(absolute, absolute.getFileName().toString(),
                    Files.size(absolute), platform, ImportFileType.CSV);
            return new Result.Success<>(new ParsedCsvPreview(fileInfo, header.headers(),
                    dataIndexes.size(), samples, header.mapping(), header.flags()));
        } catch (IOException exception) {
            return Result.Failure.of(ErrorCode.STORAGE_READ_FAILED,
                    "读取导入文件失败：" + safeMessage(exception));
        } catch (DomainValidationException exception) {
            return Result.Failure.of(ErrorCode.VALIDATION_ERROR,
                    "无法导入该文件：" + exception.getMessage());
        }
    }

    @Override
    public Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                              ImportColumnMapping confirmedMapping, boolean aiEnabled) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(parsed, "parsed");
        Objects.requireNonNull(confirmedMapping, "confirmedMapping");
        if (!confirmedMapping.hasAllRequiredColumns()) {
            return Result.Failure.of(ErrorCode.VALIDATION_ERROR, "请先确认日期、金额和收支类型列。");
        }
        List<List<String>> records;
        try {
            records = CsvFileReader.readRecords(parsed.fileInfo().sourcePath());
        } catch (IOException exception) {
            return Result.Failure.of(ErrorCode.STORAGE_READ_FAILED,
                    "读取导入文件失败：" + safeMessage(exception));
        }
        CsvHeaderDetector.DetectedHeader detected = CsvHeaderDetector.detect(records);
        List<Integer> dataIndexes = dataRowIndexes(records, detected.headerIndex());
        if (!detected.headers().equals(parsed.headers())
                || dataIndexes.size() != parsed.totalDataRows()) {
            return Result.Failure.of(ErrorCode.IMPORT_PREVIEW_STALE,
                    "文件内容已变化，请重新识别后再预览。");
        }
        Map<String, Integer> headerIndex = headerIndex(detected.headers());
        String missingColumn = missingMappedColumn(confirmedMapping, headerIndex);
        if (missingColumn != null) {
            return Result.Failure.of(ErrorCode.VALIDATION_ERROR,
                    "确认的列在文件中不存在：" + missingColumn);
        }

        AiState ai = aiState(aiEnabled);
        List<Category> enabledCategories = snapshot.data().categories().stream()
                .filter(Category::enabled)
                .toList();
        ImportDeduplicator.Index ledger = ImportDeduplicator.Index.fromLedger(snapshot);
        ImportDeduplicator.Index fileIndex = ImportDeduplicator.Index.empty();
        List<ImportRowDraft> rows = new ArrayList<>(dataIndexes.size());
        for (int index : dataIndexes) {
            MutableRow row = buildRow(index + 1, records.get(index), headerIndex, confirmedMapping,
                    snapshot, ai, enabledCategories);
            markDuplicate(row, ledger, fileIndex);
            if (!row.invalid) {
                fileIndex.add(row.date, row.time, row.type, row.parsedAmountCent, row.purpose);
            }
            // 疑似重复默认不勾选；用户可在预览页明确保留（§6.4）。
            if (row.duplicate) {
                row.selected = false;
            }
            rows.add(row.toRow());
        }
        return new Result.Success<>(new ImportSession(UUID.randomUUID(), snapshot.revision(),
                parsed.fileInfo(), confirmedMapping, ai.requested(), ai.effective(),
                ai.fallbackReason(), List.copyOf(rows), summarize(rows)));
    }

    @Override
    public ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(edit, "edit");
        int position = positionOf(session.rows(), edit.rowId());
        List<ImportRowDraft> rows = new ArrayList<>(session.rows());
        MutableRow row = MutableRow.from(rows.get(position));
        row.dateText = edit.dateText() == null ? "" : edit.dateText();
        row.type = edit.type();
        row.typeText = "";
        row.amountText = edit.amountText() == null ? "" : edit.amountText();
        row.purpose = edit.purpose() == null ? "" : edit.purpose();
        row.selected = edit.selected();
        row.explicitlySkippedInvalid = false;
        evaluateValidity(row);
        if (row.invalid) {
            row.decisionState = ImportDecisionState.PENDING;
            row.decisionNote = "";
            row.selectedCategoryId = edit.selectedCategoryId();
            row.userConfirmedCategory = false;
        } else if (edit.selectedCategoryId() == null) {
            // 行内清空分类：按契约回到 PENDING，不自动回填文件分类或 AI 建议。
            row.selectedCategoryId = null;
            row.userConfirmedCategory = false;
            row.decisionState = ImportDecisionState.PENDING;
            row.decisionNote = "需要选择分类";
        } else {
            row.selectedCategoryId = edit.selectedCategoryId();
            row.userConfirmedCategory = true;
            row.decisionState = ImportDecisionState.RESOLVED;
            row.decisionNote = "";
            if (!isUsable(snapshot, row.selectedCategoryId, row.type)) {
                row.userConfirmedCategory = false;
                row.decisionState = ImportDecisionState.PENDING;
                row.decisionNote = "所选分类已失效或与收支类型不兼容，请重新选择";
            }
        }
        row.duplicate = false;
        row.duplicateSource = "";
        ImportDeduplicator.Index fileIndex = fileIndexExcluding(rows, edit.rowId());
        if (!row.invalid && row.date != null && row.type != null && row.parsedAmountCent > 0) {
            markDuplicate(row, ImportDeduplicator.Index.fromLedger(snapshot), fileIndex);
        }
        rows.set(position, row.toRow());
        return withRows(session, List.copyOf(rows));
    }

    @Override
    public ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                            ImportBatchDecisionCommand decision) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(decision, "decision");
        List<ImportRowDraft> rows = new ArrayList<>(session.rows().size());
        for (ImportRowDraft current : session.rows()) {
            MutableRow row = MutableRow.from(current);
            applyDecision(row, decision, session, snapshot);
            rows.add(row.toRow());
        }
        return withRows(session, List.copyOf(rows));
    }

    @Override
    public Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command) {
        return commitDelegate.commit(command);
    }

    private MutableRow buildRow(int rowNumber, List<String> cells, Map<String, Integer> headerIndex,
                                ImportColumnMapping mapping, AppSnapshot snapshot, AiState ai,
                                List<Category> enabledCategories) {
        MutableRow row = new MutableRow();
        row.rowId = "row-" + rowNumber;
        row.rowNumber = rowNumber;
        row.rawCells = List.copyOf(cells);
        row.dateText = cell(cells, headerIndex, mapping.dateCol());
        row.typeText = cell(cells, headerIndex, mapping.typeCol());
        row.amountText = cell(cells, headerIndex, mapping.amountCol());
        row.purpose = cell(cells, headerIndex, mapping.purposeCol());
        row.note = cell(cells, headerIndex, mapping.noteCol());
        row.fileCategoryName = cell(cells, headerIndex, mapping.categoryCol());
        row.paymentMethod = ImportValues.parsePaymentMethod(
                cell(cells, headerIndex, mapping.paymentCol()));
        row.type = ImportValues.parseType(row.typeText);
        evaluateValidity(row);
        if (!row.invalid) {
            row.fileCategoryId = categoryIdByName(snapshot, row.fileCategoryName, row.type);
            if (ai.effective()) {
                row.aiCategoryId = suggestCategory(row, enabledCategories);
            }
            applyCategoryDecision(row, snapshot);
            row.selected = row.decisionState == ImportDecisionState.RESOLVED;
        }
        return row;
    }

    /** 校验字段并归一化日期/时间/金额；任何一项失败都记为行内错误，不抛出。 */
    private void evaluateValidity(MutableRow row) {
        row.invalid = false;
        row.invalidReason = "";
        row.parsedAmountCent = 0;
        ImportValues.ParsedDateTime parsedDateTime = ImportValues.parseDateTime(row.dateText)
                .orElse(null);
        LocalDate date = parsedDateTime == null ? null : parsedDateTime.date();
        LocalTime time = parsedDateTime == null ? null : parsedDateTime.time();
        if (date == null) {
            appendReason(row, row.dateText.isBlank() ? "缺少交易日期" : "日期格式无法识别");
        }
        if (time == null && !row.timeText.isBlank()) {
            Optional<LocalTime> parsedTime = ImportValues.parseTime(row.timeText);
            if (parsedTime.isPresent()) {
                time = parsedTime.get();
            } else {
                appendReason(row, "时间格式无法识别");
            }
        }
        if (date != null && date.isAfter(LocalDate.now(clock))) {
            appendReason(row, "发生日期晚于今天");
        }
        row.dateText = date == null ? row.dateText.strip() : date.format(DATE_TEXT);
        row.timeText = time == null ? "" : time.format(TIME_TEXT);
        row.date = date;
        row.time = time;

        if (row.type == null) {
            appendReason(row, ImportValues.isNeutralType(row.typeText)
                    ? "中性交易/不计收支" : "无法识别收支类型");
        }
        Optional<Long> cents = ImportValues.parseAmountCent(row.amountText);
        if (cents.isEmpty()) {
            appendReason(row, "金额格式无法识别");
        } else if (cents.get() < 0) {
            appendReason(row, "金额为负数，退款或冲正需人工确认");
        } else if (cents.get() == 0) {
            appendReason(row, "金额必须大于 0");
        } else {
            row.parsedAmountCent = cents.get();
        }

        row.purpose = row.purpose == null ? "" : row.purpose.strip();
        if (row.purpose.isEmpty()) {
            appendReason(row, "缺少用途或交易对方");
        } else if (codePointCount(row.purpose) > MAX_PURPOSE_CODE_POINTS) {
            appendReason(row, "用途超过 100 个字符");
        }
        if (codePointCount(row.note) > MAX_NOTE_CODE_POINTS) {
            appendReason(row, "备注超过 500 个字符");
        }
    }

    /** 预览阶段的分类判定：文件分类 → AI 建议 → 冲突 → 待确认。 */
    private void applyCategoryDecision(MutableRow row, AppSnapshot snapshot) {
        if (row.invalid) {
            row.decisionState = ImportDecisionState.PENDING;
            return;
        }
        if (row.selectedCategoryId != null) {
            if (isUsable(snapshot, row.selectedCategoryId, row.type)) {
                row.decisionState = ImportDecisionState.RESOLVED;
                row.userConfirmedCategory = true;
                row.decisionNote = "";
            } else {
                row.userConfirmedCategory = false;
                row.decisionState = ImportDecisionState.PENDING;
                row.decisionNote = "所选分类已失效或与收支类型不兼容，请重新选择";
            }
            return;
        }
        if (row.fileCategoryId != null && row.aiCategoryId != null
                && !row.fileCategoryId.equals(row.aiCategoryId)) {
            row.decisionState = ImportDecisionState.CONFLICT;
            row.decisionNote = "文件分类与 AI 建议不一致，请选择分类";
        } else if (row.fileCategoryId != null) {
            row.selectedCategoryId = row.fileCategoryId;
            row.decisionState = ImportDecisionState.RESOLVED;
        } else if (row.aiCategoryId != null) {
            row.selectedCategoryId = row.aiCategoryId;
            row.decisionState = ImportDecisionState.RESOLVED;
            row.decisionNote = "已采用 AI 建议分类";
        } else if (!row.fileCategoryName.isBlank()) {
            row.decisionState = ImportDecisionState.PENDING;
            row.decisionNote = "文件中的分类不可用，请选择分类";
        } else {
            row.decisionState = ImportDecisionState.PENDING;
            row.decisionNote = "需要选择分类";
        }
    }

    private void markDuplicate(MutableRow row, ImportDeduplicator.Index ledger,
                               ImportDeduplicator.Index fileIndex) {
        row.duplicate = false;
        row.duplicateSource = "";
        if (row.invalid) {
            return;
        }
        if (ledger.matches(row.date, row.time, row.type, row.parsedAmountCent, row.purpose)) {
            row.duplicate = true;
            row.duplicateSource = ImportDeduplicator.LEDGER_DUPLICATE_SOURCE;
        } else if (fileIndex.matches(row.date, row.time, row.type, row.parsedAmountCent,
                row.purpose)) {
            row.duplicate = true;
            row.duplicateSource = ImportDeduplicator.FILE_DUPLICATE_SOURCE;
        }
    }

    private void applyDecision(MutableRow row, ImportBatchDecisionCommand decision,
                               ImportSession session, AppSnapshot snapshot) {
        if (decision.type() == ImportBatchDecisionType.SKIP_INVALID) {
            if (row.invalid) {
                row.explicitlySkippedInvalid = true;
                row.selected = false;
                row.decisionNote = "已批量跳过无效行";
            }
            return;
        }
        if (row.invalid) {
            return;
        }
        ImportDecisionState state = row.decisionState;
        switch (decision.type()) {
            case USE_FILE -> {
                if (state == ImportDecisionState.CONFLICT) {
                    resolveWith(row, row.fileCategoryId, snapshot, "已采用文件分类");
                }
            }
            case USE_AI -> {
                if (!session.aiEffective()) {
                    throw new IllegalArgumentException("AI 建议不可用，不能按 AI 建议批量处理。");
                }
                if (state == ImportDecisionState.CONFLICT) {
                    resolveWith(row, row.aiCategoryId, snapshot, "已采用 AI 建议分类");
                }
            }
            case ASSIGN_CATEGORY -> {
                if (decision.targetCategoryId() == null) {
                    throw new IllegalArgumentException("请选择要批量指定的分类。");
                }
                if (state == ImportDecisionState.CONFLICT || state == ImportDecisionState.PENDING) {
                    if (isUsable(snapshot, decision.targetCategoryId(), row.type)) {
                        resolveWith(row, decision.targetCategoryId(), snapshot, "已批量指定分类");
                    } else {
                        row.decisionNote = "所选分类与收支类型不兼容";
                    }
                }
            }
            case USE_DEFAULT -> {
                if (state == ImportDecisionState.CONFLICT || state == ImportDecisionState.PENDING) {
                    resolveWith(row, defaultCategoryId(snapshot, row.type), snapshot, "已使用默认分类");
                }
            }
            default -> {
            }
        }
    }

    private void resolveWith(MutableRow row, UUID categoryId, AppSnapshot snapshot, String note) {
        if (!isUsable(snapshot, categoryId, row.type)) {
            return;
        }
        row.selectedCategoryId = categoryId;
        row.userConfirmedCategory = true;
        row.decisionState = ImportDecisionState.RESOLVED;
        row.decisionNote = note;
        row.selected = true;
    }

    private UUID suggestCategory(MutableRow row, List<Category> enabledCategories) {
        try {
            return advisor.suggestCategory(row.purpose, row.type, enabledCategories).orElse(null);
        } catch (RuntimeException exception) {
            // 外部建议失败只回退为“无建议”，不影响普通导入流程。
            return null;
        }
    }

    private AiState aiState(boolean aiEnabled) {
        if (!aiEnabled) {
            return new AiState(false, false, "");
        }
        if (advisor.isAvailable()) {
            return new AiState(true, true, "");
        }
        String reason = advisor.unavailableReason();
        return new AiState(true, false, reason == null ? "" : reason.strip());
    }

    private static UUID categoryIdByName(AppSnapshot snapshot, String name, BillType type) {
        if (name.isBlank() || type == null) {
            return null;
        }
        for (Category category : snapshot.data().categories()) {
            if (category.name().equals(name.strip()) && category.enabled()
                    && category.scope().supports(type)) {
                return category.id();
            }
        }
        return null;
    }

    private static UUID defaultCategoryId(AppSnapshot snapshot, BillType type) {
        Settings settings = snapshot.data().settings();
        return switch (type) {
            case INCOME -> settings.defaultIncomeCategoryId();
            case EXPENSE -> settings.defaultExpenseCategoryId();
        };
    }

    private static boolean isUsable(AppSnapshot snapshot, UUID categoryId, BillType type) {
        if (categoryId == null || type == null) {
            return false;
        }
        Category category = snapshot.categoriesById().get(categoryId);
        return category != null && category.enabled() && category.scope().supports(type);
    }

    private static ImportDeduplicator.Index fileIndexExcluding(List<ImportRowDraft> rows,
                                                               String excludedRowId) {
        ImportDeduplicator.Index index = ImportDeduplicator.Index.empty();
        for (ImportRowDraft row : rows) {
            if (row.rowId().equals(excludedRowId) || row.invalid() || row.type() == null
                    || row.parsedAmountCent() <= 0) {
                continue;
            }
            LocalDate date = ImportValues.parseDateTime(row.dateText())
                    .map(ImportValues.ParsedDateTime::date).orElse(null);
            if (date == null) {
                continue;
            }
            LocalTime time = ImportValues.parseTime(row.timeText()).orElse(null);
            index.add(date, time, row.type(), row.parsedAmountCent(), row.purpose());
        }
        return index;
    }

    private static ImportSession withRows(ImportSession session, List<ImportRowDraft> rows) {
        return new ImportSession(session.sessionId(), session.baseRevision(), session.fileInfo(),
                session.mapping(), session.aiRequested(), session.aiEffective(),
                session.aiFallbackReason(), rows, summarize(rows));
    }

    /** 预览计数与提交门禁的唯一来源；{@code canCommit} 必须与 commit 预检一致。 */
    private static ImportSessionSummary summarize(List<ImportRowDraft> rows) {
        int total = rows.size();
        int selectedValid = 0;
        int conflict = 0;
        int pending = 0;
        int duplicate = 0;
        int invalid = 0;
        int selectedInvalid = 0;
        for (ImportRowDraft row : rows) {
            if (row.duplicate()) {
                duplicate++;
            }
            if (row.invalid()) {
                invalid++;
                if (row.selected()) {
                    selectedInvalid++;
                }
                continue;
            }
            if (row.selected()) {
                selectedValid++;
            }
            if (row.decisionState() == ImportDecisionState.CONFLICT) {
                conflict++;
            } else if (row.decisionState() == ImportDecisionState.PENDING) {
                pending++;
            }
        }
        String reason = "";
        boolean canCommit = true;
        if (selectedValid == 0) {
            canCommit = false;
            reason = "没有可导入记录，请勾选至少一行有效账单。";
        } else if (selectedInvalid > 0) {
            canCommit = false;
            reason = "已勾选 " + selectedInvalid + " 行无效记录，请取消勾选或批量跳过。";
        } else if (conflict + pending > 0) {
            canCommit = false;
            reason = "还有 " + (conflict + pending) + " 行分类待确认。";
        }
        return new ImportSessionSummary(total, selectedValid, conflict, pending, duplicate, invalid,
                selectedInvalid, canCommit, reason);
    }

    private static int positionOf(List<ImportRowDraft> rows, String rowId) {
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).rowId().equals(rowId)) {
                return index;
            }
        }
        throw new IllegalArgumentException("未找到导入行：" + rowId);
    }

    private static Map<String, Integer> headerIndex(List<String> headers) {
        Map<String, Integer> positions = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            positions.putIfAbsent(headers.get(index), index);
        }
        return positions;
    }

    private static String missingMappedColumn(ImportColumnMapping mapping,
                                              Map<String, Integer> headerIndex) {
        String[] columns = {mapping.dateCol(), mapping.amountCol(), mapping.typeCol(),
                mapping.purposeCol(), mapping.categoryCol(), mapping.paymentCol(),
                mapping.noteCol(), mapping.tagCol()};
        for (String column : columns) {
            if (column != null && !column.isBlank() && !headerIndex.containsKey(column.strip())) {
                return column;
            }
        }
        return null;
    }

    private static String cell(List<String> cells, Map<String, Integer> headerIndex,
                               String columnName) {
        if (columnName == null || columnName.isBlank()) {
            return "";
        }
        Integer index = headerIndex.get(columnName.strip());
        if (index == null || index >= cells.size()) {
            return "";
        }
        String value = cells.get(index);
        return value == null ? "" : value.strip();
    }

    private static List<Integer> dataRowIndexes(List<List<String>> records, int headerIndex) {
        List<Integer> indexes = new ArrayList<>();
        for (int index = headerIndex + 1; index < records.size(); index++) {
            if (!CsvHeaderDetector.isBlank(records.get(index))) {
                indexes.add(index);
            }
        }
        return indexes;
    }

    private static boolean isCsvFile(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(".csv");
    }

    /** 识别改扩展名的 Excel/ZIP 文件：XLSX 以 PK\\x03\\x04 开头，XLS 以 OLE2 头开头。 */
    private static boolean looksLikeOfficeBinary(Path path) throws IOException {
        byte[] head = new byte[4];
        int read;
        try (InputStream input = Files.newInputStream(path)) {
            read = input.readNBytes(head, 0, head.length);
        }
        if (read < head.length) {
            return false;
        }
        boolean zip = head[0] == 0x50 && head[1] == 0x4B && head[2] == 0x03 && head[3] == 0x04;
        boolean ole2 = (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF
                && (head[2] & 0xFF) == 0x11 && (head[3] & 0xFF) == 0xE0;
        return zip || ole2;
    }

    private static int codePointCount(String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }

    private static void appendReason(MutableRow row, String reason) {
        row.invalid = true;
        row.invalidReason = row.invalidReason.isEmpty() ? reason : row.invalidReason + "；" + reason;
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    /** AI 开关的一次性判定结果，供整批预览复用，避免逐行探测端口可用性。 */
    private record AiState(boolean requested, boolean effective, String fallbackReason) {
    }

    /**
     * 行草稿的可变工作副本：导入行有 24 个字段，编辑与批处理需要多次重建不可变记录，
     * 这里集中一次转换，避免散落的多参数构造。
     */
    private static final class MutableRow {
        private String rowId = "";
        private int rowNumber;
        private List<String> rawCells = List.of();
        private String dateText = "";
        private String timeText = "";
        private String typeText = "";
        private BillType type;
        private String amountText = "";
        private long parsedAmountCent;
        private String purpose = "";
        private String note = "";
        private PaymentMethod paymentMethod;
        private String fileCategoryName = "";
        private UUID fileCategoryId;
        private UUID aiCategoryId;
        private UUID selectedCategoryId;
        private boolean userConfirmedCategory;
        private ImportDecisionState decisionState = ImportDecisionState.PENDING;
        private String decisionNote = "";
        private boolean duplicate;
        private String duplicateSource = "";
        private boolean invalid;
        private String invalidReason = "";
        private boolean explicitlySkippedInvalid;
        private boolean selected;
        private LocalDate date;
        private LocalTime time;

        private ImportRowDraft toRow() {
            return new ImportRowDraft(rowId, rowNumber, rawCells, dateText, timeText, type, amountText,
                    parsedAmountCent, purpose, note, paymentMethod, fileCategoryName, fileCategoryId,
                    aiCategoryId, selectedCategoryId, userConfirmedCategory, decisionState,
                    decisionNote, duplicate, duplicateSource, invalid, invalidReason,
                    explicitlySkippedInvalid, selected);
        }

        private static MutableRow from(ImportRowDraft row) {
            MutableRow copy = new MutableRow();
            copy.rowId = row.rowId();
            copy.rowNumber = row.rowNumber();
            copy.rawCells = row.rawCells();
            copy.dateText = row.dateText();
            copy.timeText = row.timeText();
            copy.type = row.type();
            copy.amountText = row.amountText();
            copy.parsedAmountCent = row.parsedAmountCent();
            copy.purpose = row.purpose();
            copy.note = row.note();
            copy.paymentMethod = row.paymentMethod();
            copy.fileCategoryName = row.fileCategoryName();
            copy.fileCategoryId = row.fileCategoryId();
            copy.aiCategoryId = row.aiCategoryId();
            copy.selectedCategoryId = row.selectedCategoryId();
            copy.userConfirmedCategory = row.userConfirmedCategory();
            copy.decisionState = row.decisionState();
            copy.decisionNote = row.decisionNote();
            copy.duplicate = row.duplicate();
            copy.duplicateSource = row.duplicateSource();
            copy.invalid = row.invalid();
            copy.invalidReason = row.invalidReason();
            copy.explicitlySkippedInvalid = row.explicitlySkippedInvalid();
            copy.selected = row.selected();
            return copy;
        }
    }
}
