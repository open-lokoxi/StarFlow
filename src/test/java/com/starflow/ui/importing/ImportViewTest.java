package com.starflow.ui.importing;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.bill.BillService;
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
import com.starflow.application.preferences.UiPreferences;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.ImportStatus;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.model.Settings;
import com.starflow.domain.validation.Money;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportViewTest {
    private static final Category EXPENSE = new Category(UUID.randomUUID(), "餐饮",
            CategoryScope.EXPENSE, null, "#777777", true, false,
            DomainFixtures.NOW, DomainFixtures.NOW);
    private static final Category INCOME = new Category(UUID.randomUUID(), "工资",
            CategoryScope.INCOME, null, "#777777", true, false,
            DomainFixtures.NOW, DomainFixtures.NOW);
    private static final Path FILE = Path.of(System.getProperty("java.io.tmpdir"),
            "starflow-import-view.csv").toAbsolutePath();

    @Test
    void startsAtSelectFileWithFourStepBarAndHidesDropAreaAfterSelection() throws Exception {
        Fixture fixture = fixture(false, false);
        try {
            onEdt(() -> {
                assertEquals(ImportView.Stage.SELECT_FILE, fixture.view.stage());
                assertEquals(4, fixture.view.stepLabelsForTest().size());
                assertTrue(fixture.view.dropAreaVisibleForTest());
                assertFalse(fixture.view.fileCardVisibleForTest());

                fixture.view.selectFileForTest(FILE.toFile().toPath());
                assertFalse(fixture.view.dropAreaVisibleForTest());
                assertTrue(fixture.view.fileCardVisibleForTest());
                return null;
            });
        } finally {
            fixture.close();
        }
    }

    @Test
    void rejectsExcelAndUnsupportedExtensionsWithoutCallingService() throws Exception {
        Fixture fixture = fixture(false, false);
        Path xlsx = FILE.resolveSibling("账单.xlsx");
        onEdt(() -> {
            fixture.view.selectFileForTest(xlsx);
            assertTrue(fixture.view.fileErrorTextForTest().contains("暂不支持 Excel"));
            assertEquals(ImportView.Stage.SELECT_FILE, fixture.view.stage());

            fixture.view.selectFileForTest(FILE.resolveSibling("账单.txt"));
            assertTrue(fixture.view.fileErrorTextForTest().contains("暂不支持该文件格式"));
            assertEquals(0, fixture.service.inspectCalls.size());
            return null;
        });
        fixture.close();
    }

    @Test
    void inspectFailureKeepsSelectionPage() throws Exception {
        Fixture fixture = fixture(false, false);
        fixture.service.inspectFailure = Result.Failure.of(ErrorCode.STORAGE_READ_FAILED, "无法读取");
        Files.writeString(FILE, "date,amount,type\n2026-11-18,1.00,支出");
        onEdt(() -> {
            fixture.view.selectFileForTest(FILE);
            fixture.view.continueToMapping();
            return null;
        });
        waitUntil(() -> !fixture.view.hasPendingWrite() && fixture.service.inspectCalls.size() == 1
                && onEdt(() -> fixture.view.fileErrorTextForTest().length() > 0));
        onEdt(() -> {
            assertEquals(ImportView.Stage.SELECT_FILE, fixture.view.stage());
            assertTrue(fixture.view.fileErrorTextForTest().contains("读取"));
            return null;
        });
        fixture.close();
    }

    @Test
    void autoRecognizedRequiredMappingNeedsNoManualEditAndBuildsPreviewWithRecordedArguments()
            throws Exception {
        Fixture fixture = fixture(false, false);
        prepareMapping(fixture);
        onEdt(() -> {
            assertTrue(fixture.view.generatePreviewEnabledForTest());
            return null;
        });

        onEdt(() -> {
            fixture.view.setMappingColumnForTest("date", "交易时间");
            fixture.view.setMappingColumnForTest("amount", "金额(元)");
            fixture.view.setMappingColumnForTest("type", "收/支");
            fixture.view.generatePreview();
            return null;
        });
        waitUntil(() -> fixture.service.buildCalls.size() == 1);
        onEdt(() -> {
            ImportViewTest.RecordedBuild call = fixture.service.buildCalls.getFirst();
            assertSame(fixture.snapshot, call.snapshot());
            assertSame(fixture.parsed, call.parsed());
            assertFalse(call.aiEnabled());
            assertEquals("交易时间", call.mapping().dateCol());
            assertEquals("金额(元)", call.mapping().amountCol());
            assertEquals("收/支", call.mapping().typeCol());
            assertEquals(ImportView.Stage.PREVIEW_ROWS, fixture.view.stage());
            return null;
        });
        fixture.close();
    }

    @Test
    void missingRequiredMappingBlocksPreview() throws Exception {
        Fixture fixture = fixture(false, false);
        prepareMapping(fixture);
        onEdt(() -> {
            fixture.view.setMappingColumnForTest("type", null);
            assertFalse(fixture.view.generatePreviewEnabledForTest());
            fixture.view.generatePreview();
            return null;
        });
        assertEquals(0, fixture.service.buildCalls.size());
        fixture.close();
    }

    @Test
    void restoresAiPreferenceAndSavesOnlyImportAiField() throws Exception {
        UiPreferences original = new UiPreferences(true, true, ViewMode.WEEK, LocalDate.of(2026, 10, 1),
                CalendarMetric.INCOME, List.of(EXPENSE.id()), List.of());
        Fixture fixture = fixture(false, true, original);
        onEdt(() -> {
            assertTrue(fixture.view.aiEnabledForTest());
            fixture.view.setAiEnabledForTest(false);
            return null;
        });
        waitUntil(() -> !fixture.preferenceSaves.isEmpty());
        UiPreferences saved = fixture.preferenceSaves.getFirst();
        assertFalse(saved.importAiEnabled());
        assertEquals(original.sidebarCollapsed(), saved.sidebarCollapsed());
        assertEquals(original.lastViewMode(), saved.lastViewMode());
        assertEquals(original.lastSelectedDate(), saved.lastSelectedDate());
        assertEquals(original.lastCalendarMetric(), saved.lastCalendarMetric());
        assertEquals(original.lastCategoryIds(), saved.lastCategoryIds());
        assertEquals(original.lastTagIds(), saved.lastTagIds());
        fixture.close();
    }

    @Test
    void aiUnavailableFallbackIsShownAndNormalPreviewContinues() throws Exception {
        Fixture fixture = fixture(false, true);
        prepareMapping(fixture);
        fixture.service.session = session(fixture.snapshot, true, false,
                "AI 服务不可用，使用普通导入", List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        onEdt(() -> {
            fixture.view.generatePreview();
            return null;
        });
        waitUntil(() -> fixture.service.buildCalls.size() == 1
                && onEdt(() -> fixture.view.stage() == ImportView.Stage.PREVIEW_ROWS));
        onEdt(() -> {
            assertTrue(fixture.view.aiFallbackTextForTest().contains("AI 服务不可用"));
            return null;
        });
        fixture.close();
    }

    @Test
    void previewTableHasSingleCheckboxModel() throws Exception {
        Fixture fixture = fixture(false, false);
        preparePreview(fixture, List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        onEdt(() -> {
            assertEquals(1, fixture.view.selectionColumnCountForTest());
            assertEquals("选择", fixture.view.rowsTableForTest().getColumnName(0));
            return null;
        });
        fixture.close();
    }

    @Test
    void rowEditUsesCompleteCommandAndReturnedSessionReplacesUiSummary() throws Exception {
        Fixture fixture = fixture(false, false);
        ImportRowDraft row = validRow("row-1", true, ImportDecisionState.RESOLVED);
        preparePreview(fixture, List.of(row));
        ImportSession oldSession = fixture.service.session;
        ImportRowDraft editedRow = rowWith(row, "2026-11-17", BillType.EXPENSE, "88.88", "修改后", false);
        ImportSessionSummary tweakedSummary = new ImportSessionSummary(99, 88, 7, 6, 5, 4, 3,
                false, "服务返回的阻断原因");
        fixture.service.nextUpdate = session(fixture.snapshot, false, false, "",
                List.of(editedRow), tweakedSummary);
        onEdt(() -> {
            fixture.view.selectRowForTest("row-1");
            fixture.view.setRowEditorForTest("2026-11-17", BillType.EXPENSE, "88.88",
                    "修改后", EXPENSE.id());
            fixture.view.applyRowEditorForTest();
            return null;
        });
        waitUntil(() -> fixture.service.updateCalls.size() == 1
                && onEdt(() -> fixture.view.sessionForTest() == fixture.service.nextUpdate));
        ImportRowEditCommand command = fixture.service.updateCalls.getFirst();
        assertEquals("row-1", command.rowId());
        assertEquals("2026-11-17", command.dateText());
        assertEquals(BillType.EXPENSE, command.type());
        assertEquals("88.88", command.amountText());
        assertEquals("修改后", command.purpose());
        assertEquals(EXPENSE.id(), command.selectedCategoryId());
        assertTrue(command.selected());
        onEdt(() -> {
            assertSame(oldSession, fixture.oldSessions.getFirst());
            assertTrue(fixture.view.summaryTextForTest().contains("总行数 99"));
            assertTrue(fixture.view.summaryTextForTest().contains("可提交选中行 88"));
            assertFalse(fixture.view.commitButtonForTest().isEnabled());
            return null;
        });
        fixture.close();
    }

    @Test
    void batchDecisionRecordsCommandAndConsumesReturnedSession() throws Exception {
        Fixture fixture = fixture(false, false);
        preparePreview(fixture, List.of(validRow("row-1", true, ImportDecisionState.CONFLICT)));
        ImportSession returned = session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        fixture.service.nextBatch = returned;
        onEdt(() -> {
            fixture.view.applyBatchDecisionForTest(ImportBatchDecisionType.ASSIGN_CATEGORY, EXPENSE.id());
            return null;
        });
        waitUntil(() -> fixture.service.batchCalls.size() == 1);
        ImportBatchDecisionCommand command = fixture.service.batchCalls.getFirst();
        assertEquals(ImportBatchDecisionType.ASSIGN_CATEGORY, command.type());
        assertEquals(EXPENSE.id(), command.targetCategoryId());
        onEdt(() -> {
            assertSame(returned, fixture.view.sessionForTest());
            return null;
        });
        fixture.close();
    }

    @Test
    void commitButtonGateOnlyCommitsWhenReturnedCanCommitIsTrue() throws Exception {
        Fixture fixture = fixture(false, false);
        preparePreview(fixture, List.of(validRow("row-1", false, ImportDecisionState.RESOLVED)));
        onEdt(() -> {
            assertFalse(fixture.view.commitButtonForTest().isEnabled());
            fixture.view.commitImport();
            return null;
        });
        assertEquals(0, fixture.service.commitCalls.size());
        ImportSession commitReady = session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        fixture.service.nextBatch = commitReady;
        onEdt(() -> {
            fixture.view.applyBatchDecisionForTest(ImportBatchDecisionType.USE_DEFAULT, null);
            return null;
        });
        fixture.close();
    }

    @Test
    void commitFailureKeepsPreviewAndRetryEntry() throws Exception {
        Fixture fixture = fixture(false, false);
        ImportSession ready = session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        preparePreview(fixture, ready);
        ImportRowDraft edited = validRow("row-1", true, ImportDecisionState.RESOLVED);
        fixture.service.nextUpdate = session(fixture.snapshot, false, false, "", List.of(edited));
        fixture.service.commitFailure = Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "保存失败");
        onEdt(() -> {
            fixture.view.selectRowForTest("row-1");
            fixture.view.setRowEditorForTest("2026-11-17", BillType.EXPENSE, "1.00", "保留编辑", EXPENSE.id());
            fixture.view.applyRowEditorForTest();
            return null;
        });
        waitUntil(() -> onEdt(() -> fixture.view.sessionForTest() == fixture.service.nextUpdate));
        onEdt(() -> {
            assertTrue(fixture.view.commitButtonForTest().isEnabled());
            fixture.view.commitImport();
            return null;
        });
        waitUntil(() -> fixture.service.commitCalls.size() == 1
                && onEdt(() -> fixture.view.stage() == ImportView.Stage.PREVIEW_ROWS));
        onEdt(() -> {
            assertNotNull(fixture.view.sessionForTest());
            assertFalse(fixture.view.editablePreviewAbsentForTest());
            assertTrue(fixture.view.commitButtonForTest().isEnabled());
            assertTrue(fixture.view.rePreviewPathVisibleForTest() == false);
            return null;
        });
        fixture.close();
    }

    @Test
    void staleCommitShowsRepreviewPathWithoutPartialSuccess() throws Exception {
        Fixture fixture = fixture(false, false);
        preparePreview(fixture, session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED))));
        fixture.service.commitFailure = Result.Failure.of(ErrorCode.IMPORT_PREVIEW_STALE, "预览过期");
        onEdt(() -> {
            fixture.view.commitImport();
            return null;
        });
        waitUntil(() -> fixture.service.commitCalls.size() == 1
                && onEdt(() -> fixture.view.rePreviewPathVisibleForTest()));
        onEdt(() -> {
            assertFalse(fixture.view.commitButtonForTest().isEnabled());
            assertFalse(fixture.view.editablePreviewAbsentForTest());
            assertEquals(ImportView.Stage.PREVIEW_ROWS, fixture.view.stage());
            return null;
        });
        fixture.close();
    }

    @Test
    void successfulCommitShowsOnlyResultAndViewBatchPassesIdAndLatestDate() throws Exception {
        Fixture fixture = fixture(false, false);
        preparePreview(fixture, session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED))));
        UUID batchId = UUID.randomUUID();
        LocalDate latest = LocalDate.of(2026, 11, 17);
        ImportBatch batch = new ImportBatch(batchId, BillSource.WECHAT, "bill.csv",
                com.starflow.domain.enums.ImportFileType.CSV, DomainFixtures.NOW,
                8, 5, 1, 2, 1, ImportStatus.PARTIAL);
        ImportResult result = new ImportResult(batch, 1, 0, latest);
        fixture.service.commitResult = result;
        AtomicReference<UUID> viewedBatch = new AtomicReference<>();
        AtomicReference<LocalDate> viewedDate = new AtomicReference<>();
        onEdt(() -> {
            fixture.view.setViewBatchAction((id, date) -> {
                viewedBatch.set(id);
                viewedDate.set(date);
            });
            fixture.view.commitImport();
            return null;
        });
        waitUntil(() -> fixture.service.commitCalls.size() == 1
                && onEdt(() -> fixture.view.stage() == ImportView.Stage.RESULT));
        onEdt(() -> {
            assertTrue(fixture.view.editablePreviewAbsentForTest());
            assertTrue(fixture.view.resultSuccessfulTextForTest().contains("5"));
            assertSame(result, fixture.view.resultForTest());
            return null;
        });
        onEdt(() -> {
            button(fixture.view, "查看导入批次").doClick();
            return null;
        });
        assertEquals(batchId, viewedBatch.get());
        assertEquals(latest, viewedDate.get());
        fixture.close();
    }

    @Test
    void disposeClosesExecutor() throws Exception {
        Fixture fixture = fixture(false, false);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        ImportView view = onEdt(() -> new ImportView(() -> fixture.snapshot, fixture.service,
                fixture.advisor, fixture.preferences::get, fixture::save, executor));
        onEdt(() -> {
            view.dispose();
            return null;
        });
        assertTrue(view.executorShutdownForTest());
        fixture.close();
    }

    @Test
    void duplicateRowCanBeExplicitlyRetainedOnlyThroughService() throws Exception {
        Fixture fixture = fixture(false, false);
        ImportRowDraft duplicate = duplicateRow("row-1", false);
        preparePreview(fixture, List.of(duplicate));
        ImportSession retained = session(fixture.snapshot, false, false, "",
                List.of(duplicateRow("row-1", true)));
        fixture.service.nextUpdate = retained;
        onEdt(() -> {
            assertFalse(fixture.view.sessionForTest().rows().getFirst().selected());
            fixture.view.toggleRowSelectedForTest("row-1", true);
            return null;
        });
        waitUntil(() -> fixture.service.updateCalls.size() == 1);
        ImportRowEditCommand edit = fixture.service.updateCalls.getFirst();
        assertEquals("row-1", edit.rowId());
        assertTrue(edit.selected());
        onEdt(() -> {
            assertSame(retained, fixture.view.sessionForTest());
            assertTrue(fixture.view.sessionForTest().rows().getFirst().selected());
            return null;
        });
        fixture.close();
    }

    @Test
    void staleBuildKeepsConfirmationPageAndOffersReidentifyWithoutReplay() throws Exception {
        Fixture fixture = fixture(false, false);
        prepareMapping(fixture);
        fixture.service.buildFailure = Result.Failure.of(ErrorCode.IMPORT_PREVIEW_STALE,
                "文件内容已变化");
        onEdt(() -> {
            fixture.view.generatePreview();
            return null;
        });
        waitUntil(() -> fixture.service.buildCalls.size() == 1);
        onEdt(() -> {
            assertEquals(ImportView.Stage.CONFIRM_MAPPING, fixture.view.stage());
            assertTrue(fixture.view.generatePreviewEnabledForTest());
            return null;
        });
        assertEquals(1, fixture.service.buildCalls.size());
        fixture.close();
    }

    private static Fixture fixture(boolean aiPreference, boolean aiAvailable) throws Exception {
        return fixture(aiPreference, aiAvailable, new UiPreferences(false, aiPreference, null, null,
                CalendarMetric.TOTAL, List.of(), List.of()));
    }

    private static Fixture fixture(boolean aiPreference, boolean aiAvailable,
                                   UiPreferences initialPreferences) throws Exception {
        Fixture fixture = new Fixture();
        fixture.snapshot = snapshot();
        fixture.advisor = new AiCategoryAdvisor() {
            @Override public boolean isAvailable() { return aiAvailable; }
            @Override public String unavailableReason() { return "AI 服务不可用"; }
            @Override public Optional<UUID> suggestCategory(String purpose, BillType type,
                                                            List<Category> enabledCategories) {
                return Optional.of(EXPENSE.id());
            }
        };
        fixture.preferences.set(initialPreferences);
        fixture.service.snapshot = fixture.snapshot;
        fixture.service.inspected = parsed(fixture.snapshot);
        fixture.service.session = session(fixture.snapshot, false, false, "",
                List.of(validRow("row-1", true, ImportDecisionState.RESOLVED)));
        fixture.parsed = fixture.service.inspected;
        fixture.view = onEdt(() -> new ImportView(() -> fixture.snapshot, fixture.service,
                fixture.advisor, fixture.preferences::get, fixture::save, fixture.executor));
        return fixture;
    }

    private static void prepareMapping(Fixture fixture) throws Exception {
        Files.writeString(FILE, "交易时间,收/支,金额(元)\n2026-11-18,支出,1.00");
        onEdt(() -> {
            fixture.view.selectFileForTest(FILE);
            fixture.view.continueToMapping();
            return null;
        });
        waitUntil(() -> onEdt(() -> fixture.view.stage() == ImportView.Stage.CONFIRM_MAPPING));
    }

    private static void preparePreview(Fixture fixture, List<ImportRowDraft> rows) throws Exception {
        preparePreview(fixture, session(fixture.snapshot, false, false, "", rows));
    }

    private static void preparePreview(Fixture fixture, ImportSession importSession) throws Exception {
        fixture.service.session = importSession;
        prepareMapping(fixture);
        onEdt(() -> {
            fixture.view.generatePreview();
            return null;
        });
        waitUntil(() -> onEdt(() -> fixture.view.stage() == ImportView.Stage.PREVIEW_ROWS));
        fixture.oldSessions.add(importSession);
    }

    private static ImportSession session(AppSnapshot snapshot, boolean aiRequested,
                                         boolean aiEffective, String reason, List<ImportRowDraft> rows) {
        return session(snapshot, aiRequested, aiEffective, reason, rows,
                summary(rows));
    }

    private static ImportSession session(AppSnapshot snapshot, boolean aiRequested,
                                         boolean aiEffective, String reason, List<ImportRowDraft> rows,
                                         ImportSessionSummary summary) {
        ImportFileInfo info = new ImportFileInfo(FILE, FILE.getFileName().toString(), 10L,
                BillSource.WECHAT, ImportFileType.CSV);
        return new ImportSession(UUID.randomUUID(), snapshot.revision(), info,
                new ImportColumnMapping("交易时间", "金额(元)", "收/支", null, null, null, null, null),
                aiRequested, aiEffective, reason, rows, summary);
    }

    private static ImportSessionSummary summary(List<ImportRowDraft> rows) {
        int selectedValid = (int) rows.stream().filter(row -> row.selected() && !row.invalid()).count();
        int conflicts = (int) rows.stream().filter(row -> row.decisionState() == ImportDecisionState.CONFLICT).count();
        int pending = (int) rows.stream().filter(row -> row.decisionState() == ImportDecisionState.PENDING).count();
        int invalid = (int) rows.stream().filter(ImportRowDraft::invalid).count();
        int selectedInvalid = (int) rows.stream().filter(row -> row.invalid() && row.selected()).count();
        boolean canCommit = selectedValid > 0 && selectedInvalid == 0 && conflicts + pending == 0;
        return new ImportSessionSummary(rows.size(), selectedValid, conflicts, pending, 0,
                invalid, selectedInvalid, canCommit, canCommit ? "" : "还有待处理项");
    }

    private static ImportRowDraft duplicateRow(String rowId, boolean selected) {
        ImportRowDraft row = validRow(rowId, selected, ImportDecisionState.RESOLVED);
        return new ImportRowDraft(row.rowId(), row.rowNumber(), row.rawCells(), row.dateText(),
                row.timeText(), row.type(), row.amountText(), row.parsedAmountCent(),
                row.purpose(), row.note(), row.paymentMethod(), row.fileCategoryName(),
                row.fileCategoryId(), row.aiCategoryId(), row.selectedCategoryId(),
                row.userConfirmedCategory(), row.decisionState(), row.decisionNote(), true,
                "账本中已存在相同账单", row.invalid(), row.invalidReason(),
                row.explicitlySkippedInvalid(), selected);
    }

    private static ParsedCsvPreview parsed(AppSnapshot snapshot) {
        ImportFileInfo info = new ImportFileInfo(FILE, FILE.getFileName().toString(), 10L,
                BillSource.WECHAT, ImportFileType.CSV);
        return new ParsedCsvPreview(info,
                List.of("交易时间", "收/支", "金额(元)"),
                1,
                List.of(List.of("2026-11-18", "支出", "12.50")),
                new ImportColumnMapping("交易时间", "金额(元)", "收/支", null, null, null, null, null),
                Map.of("date", true, "amount", true, "type", true));
    }

    private static ImportRowDraft validRow(String rowId, boolean selected, ImportDecisionState state) {
        return new ImportRowDraft(rowId, 6, List.of("2026-11-18", "支出", "12.50"),
                "2026-11-18", "12:10:00", BillType.EXPENSE, "12.50", 1250L, "午餐", "",
                PaymentMethod.WECHAT, "餐饮", EXPENSE.id(), null, EXPENSE.id(), true,
                state, "", false, "", false, "", false, selected);
    }

    private static ImportRowDraft rowWith(ImportRowDraft row, String dateText, BillType type,
                                          String amountText, String purpose, boolean selected) {
        return new ImportRowDraft(row.rowId(), row.rowNumber(), row.rawCells(), dateText,
                row.timeText(), type, amountText, 8888L, purpose, row.note(), row.paymentMethod(),
                row.fileCategoryName(), row.fileCategoryId(), row.aiCategoryId(),
                row.selectedCategoryId(), row.userConfirmedCategory(), row.decisionState(),
                row.decisionNote(), row.duplicate(), row.duplicateSource(), row.invalid(),
                row.invalidReason(), row.explicitlySkippedInvalid(), selected);
    }

    private static AppSnapshot snapshot() {
        Settings settings = new Settings(ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(),
                CalendarMetric.EXPENSE, null, List.of(), INCOME.id(), EXPENSE.id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW,
                List.of(), List.of(EXPENSE, INCOME), List.of(), List.of(), settings);
        return new AppSnapshot(1, data, DomainFixtures.CLOCK);
    }

    private static final class Fixture {
        private AppSnapshot snapshot;
        private ParsedCsvPreview parsed;
        private FakeImportService service = new FakeImportService();
        private AiCategoryAdvisor advisor;
        private final AtomicReference<UiPreferences> preferences =
                new AtomicReference<>(UiPreferences.defaults());
        private final List<UiPreferences> preferenceSaves = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final List<ImportSession> oldSessions = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private ImportView view;

        private Result<Void> save(UiPreferences next) {
            preferences.set(next);
            preferenceSaves.add(next);
            return new Result.Success<>(null);
        }

        private void close() throws Exception {
            if (view != null && SwingUtilities.isEventDispatchThread()) {
                view.dispose();
            } else if (view != null) {
                onEdt(() -> {
                    view.dispose();
                    return null;
                });
            }
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static final class FakeImportService implements ImportService {
        private AppSnapshot snapshot;
        private ParsedCsvPreview inspected;
        private ImportSession session;
        private ImportSession nextUpdate;
        private ImportSession nextBatch;
        private ImportResult commitResult;
        private Object inspectFailure;
        private Object buildFailure;
        private Object commitFailure;
        private final List<InspectCall> inspectCalls = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final List<RecordedBuild> buildCalls = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final List<ImportRowEditCommand> updateCalls = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final List<ImportBatchDecisionCommand> batchCalls = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final List<ImportCommitCommand> commitCalls = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform) {
            inspectCalls.add(new InspectCall(filePath, platform));
            if (inspectFailure instanceof Result.Failure<?> failure) {
                return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                        failure.sourceRow(), failure.path(), failure.technicalCause());
            }
            return new Result.Success<>(inspected);
        }

        @Override
        public Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                                  ImportColumnMapping confirmedMapping, boolean aiEnabled) {
            buildCalls.add(new RecordedBuild(snapshot, parsed, confirmedMapping, aiEnabled));
            if (buildFailure instanceof Result.Failure<?> failure) {
                return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                        failure.sourceRow(), failure.path(), failure.technicalCause());
            }
            return new Result.Success<>(session);
        }

        @Override
        public ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit) {
            updateCalls.add(edit);
            return nextUpdate == null ? session : nextUpdate;
        }

        @Override
        public ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                                ImportBatchDecisionCommand decision) {
            batchCalls.add(decision);
            return nextBatch == null ? session : nextBatch;
        }

        @Override
        public Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command) {
            commitCalls.add(command);
            if (commitFailure instanceof Result.Failure<?> failure) {
                return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                        failure.sourceRow(), failure.path(), failure.technicalCause());
            }
            if (commitResult == null) {
                return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "测试未配置提交结果");
            }
            return new Result.Success<>(CommandSuccess.committed(commitResult, 2L, List.of()));
        }
    }

    private record InspectCall(Path path, BillSource source) { }

    private record RecordedBuild(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                 ImportColumnMapping mapping, boolean aiEnabled) { }

    private static javax.swing.AbstractButton button(java.awt.Container container, String text) {
        for (javax.swing.AbstractButton candidate : components(container,
                javax.swing.AbstractButton.class)) {
            if (text.equals(candidate.getText())) {
                return candidate;
            }
        }
        throw new AssertionError("button not found: " + text);
    }

    private static <T> List<T> components(java.awt.Container container, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (java.awt.Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                matches.add(type.cast(component));
            }
            if (component instanceof java.awt.Container child) {
                matches.addAll(components(child, type));
            }
        }
        return matches;
    }

    private static <T> T onEdt(Callable<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(task.call());
                } catch (Throwable throwable) {
                    failure.set(throwable);
                }
            });
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    private static void waitUntil(Callable<Boolean> condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try {
                if (condition.call()) {
                    return;
                }
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Timed out waiting for condition");
    }
}
