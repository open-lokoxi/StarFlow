package com.starflow.infrastructure.importer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
import com.starflow.application.importing.ParsedCsvPreview;
import com.starflow.application.importing.UnavailableAiCategoryAdvisor;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;

import static com.starflow.infrastructure.importer.ImportTestSupport.CLOCK;
import static com.starflow.infrastructure.importer.ImportTestSupport.inspect;
import static com.starflow.infrastructure.importer.ImportTestSupport.preview;
import static com.starflow.infrastructure.importer.ImportTestSupport.rowByNumber;
import static com.starflow.infrastructure.importer.ImportTestSupport.wechatCsv;
import static com.starflow.infrastructure.importer.ImportTestSupport.wechatRow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvImportServiceTest {
    private static final Category DINING =
            ImportTestSupport.category("餐饮", CategoryScope.EXPENSE, true);
    private static final Category SALARY =
            ImportTestSupport.category("工资", CategoryScope.INCOME, true);
    private static final Category SHOPPING =
            ImportTestSupport.category("购物", CategoryScope.EXPENSE, true);
    private static final Category DISABLED =
            ImportTestSupport.category("停用分类", CategoryScope.EXPENSE, false);

    @TempDir
    Path tempDir;

    @Test
    void inspectReportsHeadersSamplesAndDetectionFlags() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", ""),
                wechatRow("2026-11-18 13:00:00", "收入", "公司", "工资", "收入", "5000.00",
                        "零钱", "工资", "")));

        ParsedCsvPreview parsed = inspect(service(), file, BillSource.WECHAT);

        assertEquals(10, parsed.headers().size());
        assertEquals(2, parsed.totalDataRows());
        assertEquals(2, parsed.sampleRows().size());
        assertEquals("wechat.csv", parsed.fileInfo().fileName());
        assertEquals(BillSource.WECHAT, parsed.fileInfo().platform());
        assertEquals("交易时间", parsed.detectedMapping().dateCol());
        assertEquals("收/支", parsed.detectedMapping().typeCol());
        assertTrue(parsed.autoRecognizedFlags().get("date"));
        assertTrue(parsed.autoRecognizedFlags().get("category"));
        assertFalse(parsed.autoRecognizedFlags().get("tag"));
    }

    @Test
    void inspectRejectsUnsupportedAndUnreadableFiles() throws Exception {
        Path xlsx = ImportTestSupport.writeUtf8(tempDir, "账单.xlsx", "not really excel");
        assertFailure(ErrorCode.UNSUPPORTED_FILE_TYPE,
                service().inspectFile(xlsx, BillSource.ALIPAY));

        Path renamed = tempDir.resolve("fake.csv");
        Files.write(renamed, new byte[]{0x50, 0x4B, 0x03, 0x04, 0x00, 0x00});
        assertFailure(ErrorCode.UNSUPPORTED_FILE_TYPE,
                service().inspectFile(renamed, BillSource.ALIPAY));

        assertFailure(ErrorCode.STORAGE_READ_FAILED,
                service().inspectFile(tempDir.resolve("missing.csv"), BillSource.WECHAT));

        Path empty = ImportTestSupport.writeUtf8(tempDir, "empty.csv", "");
        assertFailure(ErrorCode.UNSUPPORTED_FORMAT,
                service().inspectFile(empty, BillSource.WECHAT));
    }

    @Test
    void previewResolvesRowsByFileCategoryAndComputesGate() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", ""),
                wechatRow("2026-11-18 13:00:00", "收入", "公司", "工资", "收入", "\"5,000.00\"",
                        "零钱", "工资", ""),
                wechatRow("2026-11-19 09:00:00", "转账", "张三", "转账", "不计收支", "20.00",
                        "零钱", "餐饮", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);

        ImportRowDraft expense = rowByNumber(session, 6).orElseThrow();
        assertEquals(ImportDecisionState.RESOLVED, expense.decisionState());
        assertTrue(expense.selected());
        assertEquals(1250L, expense.parsedAmountCent());
        assertEquals(LocalDate.of(2026, 11, 18).toString(), expense.dateText());
        assertEquals("12:10:00", expense.timeText());
        assertEquals(DINING.id(), expense.selectedCategoryId());
        assertEquals(PaymentMethod.WECHAT, expense.paymentMethod());

        ImportRowDraft income = rowByNumber(session, 7).orElseThrow();
        assertEquals(BillType.INCOME, income.type());
        assertEquals(500000L, income.parsedAmountCent());
        assertEquals(SALARY.id(), income.selectedCategoryId());

        ImportRowDraft neutral = rowByNumber(session, 8).orElseThrow();
        assertTrue(neutral.invalid());
        assertFalse(neutral.selected());
        assertTrue(neutral.invalidReason().contains("中性交易"));

        assertEquals(3, session.summary().totalRows());
        assertEquals(2, session.summary().selectedValidRows());
        assertEquals(1, session.summary().invalidRows());
        assertTrue(session.summary().canCommit());
        assertEquals("", session.summary().commitBlockReason());
        assertEquals(3L, session.baseRevision());
    }

    @Test
    void previewFlagsFutureDateBadAmountAndMissingPurposeAsInvalid() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-12-31 10:00:00", "支出", "未来商店", "预售", "支出", "10.00",
                        "微信零钱", "购物", ""),
                wechatRow("2026-11-18 10:00:00", "支出", "商店", "不好金额", "支出", "abc",
                        "微信零钱", "购物", ""),
                wechatRow("2026-11-18 11:00:00", "支出", "商店", "", "支出", "10.00",
                        "微信零钱", "购物", ""),
                wechatRow("2026-11-18 12:00:00", "支出", "商店", "正常", "支出", "10.00",
                        "微信零钱", "购物", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);

        assertTrue(rowByNumber(session, 6).orElseThrow().invalidReason().contains("晚于今天"));
        assertTrue(rowByNumber(session, 7).orElseThrow().invalidReason().contains("金额格式"));
        assertTrue(rowByNumber(session, 8).orElseThrow().invalidReason().contains("缺少用途"));
        assertFalse(rowByNumber(session, 6).orElseThrow().selected());
        assertTrue(rowByNumber(session, 9).orElseThrow().selected());
        assertEquals(3, session.summary().invalidRows());
        assertTrue(session.summary().canCommit());
    }

    @Test
    void previewMarksLedgerDuplicateAndDeselectsButKeepsRetentionPossible() throws Exception {
        Bill existing = ImportTestSupport.bill(DINING, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 10), 1250L, "校园午餐");
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "校园午餐", "支出", "12.50",
                        "微信零钱", "餐饮", ""),
                wechatRow("2026-11-18 12:30:00", "支出", "便利店", "矿泉水", "支出", "3.00",
                        "微信零钱", "购物", "")));

        ImportSession session = preview(service(), snapshot(existing), file, BillSource.WECHAT, false);

        ImportRowDraft duplicate = rowByNumber(session, 6).orElseThrow();
        assertTrue(duplicate.duplicate());
        assertEquals(ImportDeduplicator.LEDGER_DUPLICATE_SOURCE, duplicate.duplicateSource());
        assertFalse(duplicate.selected());
        assertEquals(1, session.summary().duplicateRows());
        assertTrue(session.summary().canCommit());

        ImportSession retained = service().updateRow(snapshot(existing), session, new ImportRowEditCommand(
                duplicate.rowId(), duplicate.dateText(), BillType.EXPENSE, "12.50", "校园午餐",
                DINING.id(), true));
        assertTrue(rowByNumber(retained, 6).orElseThrow().selected());
        assertTrue(rowByNumber(retained, 6).orElseThrow().duplicate());
    }

    @Test
    void previewTreatsDateOnlyRowAsDuplicateOfTimedLedgerBill() throws Exception {
        Bill existing = ImportTestSupport.bill(DINING, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 18, 12, 10), 1250L, "校园午餐");
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18", "支出", "校园餐厅", "校园午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));

        ImportSession session = preview(service(), snapshot(existing), file, BillSource.WECHAT, false);

        ImportRowDraft row = rowByNumber(session, 6).orElseThrow();
        assertTrue(row.duplicate());
        assertEquals("", row.timeText());
    }

    @Test
    void previewMarksInFileDuplicateOfEarlierRow() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "校园午餐", "支出", "12.50",
                        "微信零钱", "餐饮", ""),
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "校园午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);

        assertFalse(rowByNumber(session, 6).orElseThrow().duplicate());
        ImportRowDraft second = rowByNumber(session, 7).orElseThrow();
        assertTrue(second.duplicate());
        assertEquals(ImportDeduplicator.FILE_DUPLICATE_SOURCE, second.duplicateSource());
        assertFalse(second.selected());
    }

    @Test
    void previewUsesAiSuggestionWhenFileHasNoCategory() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "ai.csv", csvWithoutCategory());
        AiCategoryAdvisor advisor = new FixedAdvisor(true, DINING.id(), "");

        ImportSession session = preview(service(advisor), snapshot(), file, BillSource.WECHAT, true);

        assertTrue(session.aiRequested());
        assertTrue(session.aiEffective());
        assertEquals("", session.aiFallbackReason());
        ImportRowDraft row = rowByNumber(session, 2).orElseThrow();
        assertEquals(DINING.id(), row.selectedCategoryId());
        assertEquals(DINING.id(), row.aiCategoryId());
        assertTrue(row.decisionNote().contains("AI"));
        assertTrue(row.selected());

        ImportSession withoutAi = preview(service(advisor), snapshot(), file, BillSource.WECHAT, false);
        assertFalse(withoutAi.aiRequested());
        assertFalse(withoutAi.aiEffective());
        assertEquals(ImportDecisionState.PENDING,
                rowByNumber(withoutAi, 2).orElseThrow().decisionState());
    }

    @Test
    void previewMarksAiConflictWithFileCategoryAndBlocksCommit() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "购物", "")));
        AiCategoryAdvisor advisor = new FixedAdvisor(true, DINING.id(), "");

        ImportSession session = preview(service(advisor), snapshot(), file, BillSource.WECHAT, true);

        ImportRowDraft row = rowByNumber(session, 6).orElseThrow();
        assertEquals(ImportDecisionState.CONFLICT, row.decisionState());
        assertNull(row.selectedCategoryId());
        assertEquals(SHOPPING.id(), row.fileCategoryId());
        assertEquals(DINING.id(), row.aiCategoryId());
        assertEquals(1, session.summary().conflictRows());
        assertFalse(session.summary().canCommit());
        assertEquals("没有可导入记录，请勾选至少一行有效账单。",
                session.summary().commitBlockReason());
    }

    @Test
    void previewReportsAiFallbackReasonWhenUnavailable() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "ai.csv", csvWithoutCategory());

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, true);

        assertTrue(session.aiRequested());
        assertFalse(session.aiEffective());
        assertFalse(session.aiFallbackReason().isBlank());
    }

    @Test
    void previewTreatsUnknownOrDisabledCategoryAsPending() throws Exception {
        AppSnapshot snapshot = snapshot();
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "不存在分类", ""),
                wechatRow("2026-11-18 12:20:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "停用分类", ""),
                wechatRow("2026-11-18 12:30:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "", "")));

        ImportSession session = preview(service(), snapshot, file, BillSource.WECHAT, false);

        for (int rowNumber : List.of(6, 7, 8)) {
            ImportRowDraft row = rowByNumber(session, rowNumber).orElseThrow();
            assertEquals(ImportDecisionState.PENDING, row.decisionState());
            assertFalse(row.selected());
        }
        assertEquals(3, session.summary().pendingRows());
        assertFalse(session.summary().canCommit());
    }

    @Test
    void buildPreviewRejectsChangedFileAndIncompleteMapping() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));
        ParsedCsvPreview parsed = inspect(service(), file, BillSource.WECHAT);

        assertFailure(ErrorCode.VALIDATION_ERROR, service().buildPreview(snapshot(), parsed,
                new ImportColumnMapping(null, null, null, null, null, null, null, null), false));

        Files.writeString(file, wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", ""),
                wechatRow("2026-11-18 12:20:00", "支出", "便利店", "水", "支出", "3.00",
                        "微信零钱", "购物", "")));
        assertFailure(ErrorCode.IMPORT_PREVIEW_STALE, service().buildPreview(snapshot(), parsed,
                parsed.detectedMapping(), false));
    }

    @Test
    void updateRowRevalidatesFieldsAndSelection() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-19 09:00:00", "转账", "张三", "转账", "不计收支", "20.00",
                        "零钱", "餐饮", "")));
        AppSnapshot snapshot = snapshot();
        ImportSession session = preview(service(), snapshot, file, BillSource.WECHAT, false);
        ImportRowDraft neutral = rowByNumber(session, 6).orElseThrow();
        assertTrue(neutral.invalid());

        ImportSession fixed = service().updateRow(snapshot, session, new ImportRowEditCommand(
                neutral.rowId(), "2026-11-19", BillType.EXPENSE, "20.00", "转账", DINING.id(), true));
        ImportRowDraft row = rowByNumber(fixed, 6).orElseThrow();
        assertFalse(row.invalid());
        assertEquals(ImportDecisionState.RESOLVED, row.decisionState());
        assertEquals(2000L, row.parsedAmountCent());
        assertTrue(row.selected());
        assertTrue(fixed.summary().canCommit());

        ImportSession broken = service().updateRow(snapshot, fixed, new ImportRowEditCommand(
                row.rowId(), "2026-11-19", BillType.EXPENSE, "abc", "转账", DINING.id(), true));
        ImportRowDraft invalid = rowByNumber(broken, 6).orElseThrow();
        assertTrue(invalid.invalid());
        assertEquals(0L, invalid.parsedAmountCent());
        assertEquals(1, broken.summary().selectedInvalidRows());
        assertFalse(broken.summary().canCommit());

        ImportSession pending = service().updateRow(snapshot, fixed, new ImportRowEditCommand(
                row.rowId(), "2026-11-19", BillType.EXPENSE, "20.00", "转账", null, false));
        assertEquals(ImportDecisionState.PENDING,
                rowByNumber(pending, 6).orElseThrow().decisionState());
        assertFalse(pending.summary().canCommit());
    }

    @Test
    void selectedInvalidRowBlocksCommitEvenWhenAValidRowIsSelected() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-19 09:00:00", "转账", "张三", "转账", "不计收支", "20.00",
                        "零钱", "", ""),
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));
        AppSnapshot snapshot = snapshot();
        ImportSession session = preview(service(), snapshot, file, BillSource.WECHAT, false);
        ImportRowDraft invalid = rowByNumber(session, 6).orElseThrow();

        ImportSession selected = service().updateRow(snapshot, session, new ImportRowEditCommand(
                invalid.rowId(), invalid.dateText(), null, "20.00", "转账", null, true));

        assertFalse(selected.summary().canCommit());
        assertEquals(1, selected.summary().selectedValidRows());
        assertEquals(1, selected.summary().selectedInvalidRows());
        assertTrue(selected.summary().commitBlockReason().contains("无效"));
    }

    @Test
    void batchAssignCategoryResolvesPendingRowsAndSelectsThem() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "", ""),
                wechatRow("2026-11-18 12:20:00", "支出", "便利店", "水", "支出", "3.00",
                        "微信零钱", "", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);
        assertFalse(session.summary().canCommit());

        ImportSession resolved = service().applyBatchDecision(snapshot(), session,
                new ImportBatchDecisionCommand(ImportBatchDecisionType.ASSIGN_CATEGORY, DINING.id()));

        for (int rowNumber : List.of(6, 7)) {
            ImportRowDraft row = rowByNumber(resolved, rowNumber).orElseThrow();
            assertEquals(ImportDecisionState.RESOLVED, row.decisionState());
            assertEquals(DINING.id(), row.selectedCategoryId());
            assertTrue(row.selected());
        }
        assertTrue(resolved.summary().canCommit());
    }

    @Test
    void batchUseFileAndUseAiResolveConflicts() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "购物", "")));
        AiCategoryAdvisor advisor = new FixedAdvisor(true, DINING.id(), "");
        ImportSession session = preview(service(advisor), snapshot(), file, BillSource.WECHAT, true);
        assertEquals(1, session.summary().conflictRows());

        ImportSession byFile = service(advisor).applyBatchDecision(snapshot(), session,
                new ImportBatchDecisionCommand(ImportBatchDecisionType.USE_FILE, null));
        assertEquals(SHOPPING.id(), rowByNumber(byFile, 6).orElseThrow().selectedCategoryId());
        assertTrue(rowByNumber(byFile, 6).orElseThrow().selected());
        assertTrue(byFile.summary().canCommit());

        ImportSession byAi = service(advisor).applyBatchDecision(snapshot(), session,
                new ImportBatchDecisionCommand(ImportBatchDecisionType.USE_AI, null));
        assertEquals(DINING.id(), rowByNumber(byAi, 6).orElseThrow().selectedCategoryId());
        assertTrue(byAi.summary().canCommit());
    }

    @Test
    void batchUseAiRejectedWhenAdvisorUnavailable() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "ai.csv", csvWithoutCategory());
        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, true);

        assertThrows(IllegalArgumentException.class, () -> service().applyBatchDecision(snapshot(),
                session, new ImportBatchDecisionCommand(ImportBatchDecisionType.USE_AI, null)));
    }

    @Test
    void batchUseDefaultAssignsDefaultCategoryPerType() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "", ""),
                wechatRow("2026-11-18 13:00:00", "收入", "公司", "兼职", "收入", "100.00",
                        "零钱", "", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);
        ImportSession resolved = service().applyBatchDecision(snapshot(), session,
                new ImportBatchDecisionCommand(ImportBatchDecisionType.USE_DEFAULT, null));

        assertEquals(DINING.id(), rowByNumber(resolved, 6).orElseThrow().selectedCategoryId());
        assertEquals(SALARY.id(), rowByNumber(resolved, 7).orElseThrow().selectedCategoryId());
        assertTrue(resolved.summary().canCommit());
    }

    @Test
    void batchSkipInvalidMarksRowsSkippedAndUnselected() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-19 09:00:00", "转账", "张三", "转账", "不计收支", "20.00",
                        "零钱", "", ""),
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);
        ImportSession skipped = service().applyBatchDecision(snapshot(), session,
                new ImportBatchDecisionCommand(ImportBatchDecisionType.SKIP_INVALID, null));

        ImportRowDraft invalid = rowByNumber(skipped, 6).orElseThrow();
        assertTrue(invalid.invalid());
        assertTrue(invalid.explicitlySkippedInvalid());
        assertFalse(invalid.selected());
        assertTrue(skipped.summary().canCommit());
    }

    @Test
    void updateRowRejectsUnknownRowId() throws Exception {
        Path file = ImportTestSupport.writeUtf8(tempDir, "wechat.csv", wechatCsv(
                wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "餐饮", "")));
        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);

        assertThrows(IllegalArgumentException.class, () -> service().updateRow(snapshot(), session,
                new ImportRowEditCommand("missing", "2026-11-18", BillType.EXPENSE, "1.00", "x",
                        DINING.id(), true)));
    }

    @Test
    void previewParsesGbkExportEndToEnd() throws Exception {
        Path file = ImportTestSupport.write(tempDir, "gbk.csv", wechatCsv(
                        wechatRow("2026-11-18 12:10:00", "支出", "校园餐厅", "午餐", "支出", "12.50",
                                "微信零钱", "餐饮", "与同学一起吃")),
                Charset.forName("GBK"));

        ImportSession session = preview(service(), snapshot(), file, BillSource.WECHAT, false);

        ImportRowDraft row = rowByNumber(session, 6).orElseThrow();
        assertEquals("校园餐厅", row.rawCells().get(2));
        assertEquals("午餐", row.purpose());
        assertEquals(DINING.id(), row.selectedCategoryId());
        assertTrue(row.selected());
    }

    @Test
    void commitDelegatesToCommitDelegate() {
        StubCommitService delegate = new StubCommitService();
        CsvImportService service = new CsvImportService(delegate, CLOCK,
                new UnavailableAiCategoryAdvisor());
        ImportFileInfo fileInfo = new ImportFileInfo(
                Path.of("C:/tmp/demo.csv").toAbsolutePath(), "demo.csv", 10,
                BillSource.WECHAT, ImportFileType.CSV);
        ImportCommitCommand command = new ImportCommitCommand(UUID.randomUUID(), 1L, fileInfo,
                List.of());

        Result<CommandSuccess<ImportResult>> result = service.commit(command);

        assertSame(delegate.result, result);
        assertSame(command, delegate.received);
    }

    private static CsvImportService service() {
        return service(new UnavailableAiCategoryAdvisor());
    }

    private static CsvImportService service(AiCategoryAdvisor advisor) {
        return new CsvImportService(new StubCommitService(), CLOCK, advisor);
    }

    private static AppSnapshot snapshot(Bill... bills) {
        return ImportTestSupport.snapshot(List.of(DINING, SALARY, SHOPPING, DISABLED),
                List.of(bills));
    }

    private static String csvWithoutCategory() {
        return String.join("\n",
                "交易时间,交易对方,商品,收/支,金额(元),支付方式,备注",
                "2026-11-18 12:10:00,校园餐厅,午餐,支出,12.50,微信零钱,",
                "");
    }

    private static void assertFailure(ErrorCode expected, Result<?> result) {
        Result.Failure<?> failure = assertInstanceOf(Result.Failure.class, result);
        assertEquals(expected, failure.code());
        assertNotNull(failure.message());
    }

    private static final class FixedAdvisor implements AiCategoryAdvisor {
        private final boolean available;
        private final UUID suggestion;
        private final String reason;

        private FixedAdvisor(boolean available, UUID suggestion, String reason) {
            this.available = available;
            this.suggestion = suggestion;
            this.reason = reason;
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public String unavailableReason() {
            return reason;
        }

        @Override
        public Optional<UUID> suggestCategory(String purpose, BillType type,
                                              List<Category> enabledCategories) {
            return Optional.ofNullable(suggestion);
        }
    }

    private static final class StubCommitService implements ImportService {
        private ImportCommitCommand received;
        private final Result<CommandSuccess<ImportResult>> result =
                Result.Failure.of(ErrorCode.VALIDATION_ERROR, "stub");

        @Override
        public Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<ImportSession> buildPreview(AppSnapshot snapshot,
                                                  ParsedCsvPreview parsed,
                                                  ImportColumnMapping confirmedMapping,
                                                  boolean aiEnabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ImportSession updateRow(AppSnapshot snapshot, ImportSession session,
                                       ImportRowEditCommand edit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                                ImportBatchDecisionCommand decision) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command) {
            received = command;
            return result;
        }
    }
}
