package com.starflow.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.AbstractButton;
import javax.swing.JDialog;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.bootstrap.DefaultBackgroundTaskExecutor;
import com.starflow.application.bill.DefaultBillService;
import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.entry.DefaultEntryService;
import com.starflow.application.importing.StubImportService;
import com.starflow.application.importing.UnavailableAiCategoryAdvisor;
import com.starflow.application.preferences.UiPreferences;
import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.statistics.SelectionState;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.query.StubQueryService;
import com.starflow.application.statistics.StubStatisticsService;
import com.starflow.application.metadata.DefaultMetadataService;
import com.starflow.application.metadata.DefaultMetadataUsageService;
import com.starflow.application.persistence.DataRepository;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.Bill;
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
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.support.DomainFixtures;
import com.starflow.ui.bills.BillsPageState;
import com.starflow.ui.bills.BillsView;
import com.starflow.ui.importing.ImportView;
import com.starflow.ui.navigation.PageId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarFlowWindowTest {
    @Test
    void billsPreferencesRoundTripFrozenPageState() {
        BillsPageState defaults = new BillsPageState(null, ViewMode.MONTH,
                LocalDate.of(2026, 11, 19), BillQuery.none(), BillSortKey.OCCURRED_DESC,
                SelectionState.none(), 0, null);
        BillsPageState state = new BillsPageState(
                new com.starflow.domain.statistics.DateRange(LocalDate.of(2026, 10, 1),
                        LocalDate.of(2026, 12, 1)),
                ViewMode.WEEK, LocalDate.of(2026, 11, 20),
                new BillQuery(java.util.Set.of(BillType.EXPENSE),
                        java.util.Set.of(DomainFixtures.category().id()),
                        java.util.Set.of(DomainFixtures.tag().id()), "咖啡", null),
                BillSortKey.AMOUNT_DESC, SelectionState.none(), 123, null);
        UiPreferences preferences = StarFlowWindow.withBillsState(UiPreferences.defaults(), state);
        BillsPageState restored = StarFlowWindow.restoreBillsState(preferences, defaults);

        assertEquals(ViewMode.WEEK, restored.granularityOverride());
        assertEquals(LocalDate.of(2026, 11, 20), restored.anchorDate());
        assertEquals(java.util.Set.of(BillType.EXPENSE), restored.query().types());
        assertEquals(state.query().categoryIds(), restored.query().categoryIds());
        assertEquals(state.query().tagIds(), restored.query().tagIds());
        assertEquals("", restored.query().keyword());
        assertEquals(1, restored.query().categoryIds().size());
        assertEquals(1, restored.query().tagIds().size());
    }

    @Test
    void closeWaitsForBillWriteBeforeDisposingWindow() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        Bill bill = DomainFixtures.bill();
        AppData data = DomainFixtures.appData(DomainFixtures.category(), List.of(bill),
                List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings());
        AppSnapshot snapshot = new AppSnapshot(1, data, DomainFixtures.CLOCK);
        Path dataDirectory = Path.of(System.getProperty("java.io.tmpdir"),
                "starflow-window-close-test").toAbsolutePath();
        AppPaths paths = new AppPaths(dataDirectory);
        BlockingBillService billService = new BlockingBillService();
        StarFlowWindow window = onEdt(() -> new StarFlowWindow(paths,
                appContext(paths, snapshot), null, null, null, null, billService,
                () -> 0, () -> 0));
        try {
            onEdt(() -> {
                window.show();
                window.navigateForTest(PageId.BILLS);
                window.billsViewForTest().deleteBill(bill, true);
                return null;
            });
            assertTrue(billService.started.await(5, TimeUnit.SECONDS));

            assertFalse(onEdt(window::requestCloseForTest));
            assertTrue(onEdt(window::isDisplayableForTest));

            billService.release.countDown();
            waitUntil(() -> !onEdt(window::isDisplayableForTest));
        } finally {
            billService.release.countDown();
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
        }
    }

    @Test
    void cleanEditLeavingPrimaryNavigationDoesNotReuseStaleEditState() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        Bill bill = DomainFixtures.bill();
        AppData data = DomainFixtures.appData(DomainFixtures.category(), List.of(bill),
                List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings());
        AppSnapshot snapshot = new AppSnapshot(1, data, DomainFixtures.CLOCK);
        Path dataDirectory = Path.of(System.getProperty("java.io.tmpdir"), "starflow-window-test")
                .toAbsolutePath();
        AppPaths paths = new AppPaths(dataDirectory);
        StarFlowWindow window = onEdt(() -> new StarFlowWindow(paths,
                appContext(paths, snapshot), null, null, null, null, null,
                () -> 0, () -> 0));
        try {
            onEdt(() -> {
                assertTrue(window.navigateForTest(PageId.BILLS));
                BillsView billsView = window.billsViewForTest();
                button(billsView, "编辑").doClick();
                return null;
            });
            JDialog editDialog = onEdt(() -> java.util.Arrays.stream(
                            java.awt.Window.getWindows())
                    .filter(JDialog.class::isInstance)
                    .map(JDialog.class::cast)
                    .filter(dialog -> "编辑账单".equals(dialog.getTitle()))
                    .findFirst().orElse(null));
            assertTrue(editDialog != null && editDialog.isShowing());
            onEdt(() -> {
                editDialog.dispose();
                return null;
            });
            assertFalse(onEdt(() -> window.entryViewForTest().isEditing()));
        } finally {
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
        }
    }

    @Test
    void importPageIsRealViewAndBatchNavigationRestoresFilterAndAnchor() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        AppSnapshot snapshot = new AppSnapshot(1,
                DomainFixtures.appData(DomainFixtures.category(), List.of(DomainFixtures.bill()),
                        List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings()),
                DomainFixtures.CLOCK);
        Path dataDirectory = Path.of(System.getProperty("java.io.tmpdir"),
                "starflow-window-import-view-test").toAbsolutePath();
        AppPaths paths = new AppPaths(dataDirectory);
        StarFlowWindow window = onEdt(() -> new StarFlowWindow(paths,
                appContext(paths, snapshot), null, null, null, null, null, () -> 0, () -> 0));
        try {
            onEdt(() -> {
                assertTrue(window.navigateForTest(PageId.IMPORT));
                assertTrue(window.importViewForTest() instanceof ImportView);
                assertFalse(window.importViewForTest().getComponentCount() == 1
                        && window.importViewForTest().getComponent(0) instanceof javax.swing.JLabel);
                return null;
            });
            UUID batchId = UUID.randomUUID();
            LocalDate latest = LocalDate.of(2026, 11, 18);
            java.lang.reflect.Method method = StarFlowWindow.class.getDeclaredMethod(
                    "openImportedBatch", UUID.class, LocalDate.class);
            method.setAccessible(true);
            onEdt(() -> {
                try {
                    method.invoke(window, batchId, latest);
                } catch (ReflectiveOperationException exception) {
                    throw new AssertionError(exception);
                }
                return null;
            });
            BillsPageState state = onEdt(window.billsViewForTest()::captureState);
            assertEquals(batchId, state.query().importBatchId());
            assertEquals(latest, state.anchorDate());
        } finally {
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
        }
    }

    @Test
    void closeWaitsForImportCommitBeforeDisposingWindow() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        AppSnapshot snapshot = new AppSnapshot(1,
                DomainFixtures.appData(DomainFixtures.category(), List.of(),
                        List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings()),
                DomainFixtures.CLOCK);
        Path dataDirectory = Path.of(System.getProperty("java.io.tmpdir"),
                "starflow-window-import-close-test").toAbsolutePath();
        AppPaths paths = new AppPaths(dataDirectory);
        BlockingImportService blocking = new BlockingImportService(snapshot);
        StarFlowWindow window = onEdt(() -> new StarFlowWindow(paths,
                appContext(paths, snapshot, blocking), null, null, null, null, null, () -> 0, () -> 0));
        try {
            onEdt(() -> {
                window.show();
                window.navigateForTest(PageId.IMPORT);
                window.importViewForTest().setPreviewSessionForTest(blocking.session);
                window.importViewForTest().commitImport();
                return null;
            });
            assertTrue(blocking.started.await(5, TimeUnit.SECONDS));
            assertFalse(onEdt(window::requestCloseForTest));
            assertTrue(onEdt(window::isDisplayableForTest));
            blocking.release.countDown();
            waitUntil(() -> !onEdt(window::isDisplayableForTest));
        } finally {
            blocking.release.countDown();
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
        }
    }

    @Test
    void disposingWindowUnregistersDataChangedListener() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        AppSnapshot snapshot = new AppSnapshot(1,
                DomainFixtures.appData(DomainFixtures.category(), List.of(),
                        List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings()),
                DomainFixtures.CLOCK);
        Path dataDirectory = Path.of(System.getProperty("java.io.tmpdir"),
                "starflow-window-listener-test").toAbsolutePath();
        AppPaths paths = new AppPaths(dataDirectory);
        AppContext context = appContext(paths, snapshot);
        AtomicBoolean disposedActionRan = new AtomicBoolean();
        StarFlowWindow window = onEdt(() -> new StarFlowWindow(paths, context,
                null, null, null, null, context.billService(), () -> 0, () -> 0));
        DataChangedListener listener = onEdt(() -> {
            DataChangedListener value = window.dataChangedListener();
            window.setWindowDisposedAction(() -> {
                disposedActionRan.set(true);
                context.commitCoordinator().removeListener(value);
            });
            context.commitCoordinator().addListener(value);
            return value;
        });
        try {
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
            assertTrue(disposedActionRan.get());
            assertFalse(context.commitCoordinator().removeListener(listener));
        } finally {
            onEdt(() -> {
                window.disposeForTest();
                return null;
            });
        }
    }

    private static JTable table(Container container) {
        List<JTable> tables = new ArrayList<>();
        collect(container, JTable.class, tables);
        if (tables.isEmpty()) {
            throw new AssertionError("JTable not found");
        }
        return tables.get(0);
    }

    private static AbstractButton button(Container container, String text) {
        List<AbstractButton> buttons = new ArrayList<>();
        collect(container, AbstractButton.class, buttons);
        for (AbstractButton button : buttons) {
            if (text.equals(button.getText())) {
                return button;
            }
        }
        throw new AssertionError("Button not found: " + text);
    }

    private static <T> void collect(Container container, Class<T> type, List<T> matches) {
        for (Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                matches.add(type.cast(component));
            }
            if (component instanceof Container child) {
                collect(child, type, matches);
            }
        }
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

    private static AppContext appContext(AppPaths paths, AppSnapshot snapshot) {
        return appContext(paths, snapshot, new StubImportService());
    }

    private static AppContext appContext(AppPaths paths, AppSnapshot snapshot,
                                         com.starflow.application.importing.ImportService importService) {
        SnapshotStore store = new SnapshotStore(snapshot);
        DataRepository repository = new MemoryRepository(snapshot.data());
        CommitCoordinator coordinator = new CommitCoordinator(
                store, repository, DomainFixtures.CLOCK, List.of());
        DefaultBillService billService = new DefaultBillService(
                store, coordinator, DomainFixtures.CLOCK);
        return new AppContext(snapshot, DomainFixtures.CLOCK, paths, store, coordinator,
                billService, new DefaultMetadataService(coordinator, DomainFixtures.CLOCK),
                new DefaultMetadataUsageService(store), new DefaultEntryService(billService),
                new DefaultBackgroundTaskExecutor(), testPreferencesStore(), new StubQueryService(),
                new StubStatisticsService(), importService,
                new UnavailableAiCategoryAdvisor(), new NoopInstanceLock());
    }

    private static UiPreferencesStore testPreferencesStore() {
        return new UiPreferencesStore() {
            @Override
            public UiPreferences load() {
                return UiPreferences.defaults();
            }

            @Override
            public com.starflow.application.result.Result<Void> save(UiPreferences preferences) {
                return new com.starflow.application.result.Result.Success<>(null);
            }
        };
    }


    private static final class BlockingImportService implements ImportService {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final ImportSession session;

        private BlockingImportService(AppSnapshot snapshot) {
            ImportFileInfo info = new ImportFileInfo(Path.of("C:/tmp/import.csv").toAbsolutePath(),
                    "import.csv", 10L, com.starflow.domain.enums.BillSource.WECHAT,
                    ImportFileType.CSV);
            ImportRowDraft row = new ImportRowDraft("row-1", 6,
                    List.of("2026-11-18", "支出", "12.50"), "2026-11-18", "12:10:00",
                    com.starflow.domain.enums.BillType.EXPENSE, "12.50", 1250L, "午餐", "",
                    PaymentMethod.WECHAT, "餐饮", DomainFixtures.category().id(), null,
                    DomainFixtures.category().id(), true, ImportDecisionState.RESOLVED, "",
                    false, "", false, "", false, true);
            ImportSessionSummary summary = new ImportSessionSummary(1, 1, 0, 0, 0,
                    0, 0, true, "");
            this.session = new ImportSession(UUID.randomUUID(), snapshot.revision(), info,
                    new ImportColumnMapping("交易时间", "金额(元)", "收/支", null, null, null, null, null),
                    false, false, "", List.of(row), summary);
        }

        @Override
        public Result<ParsedCsvPreview> inspectFile(Path filePath,
                com.starflow.domain.enums.BillSource platform) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                ImportColumnMapping confirmedMapping, boolean aiEnabled) {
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
            started.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release import commit");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("import commit interrupted", exception);
            }
            return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "test import failure");
        }
    }

    private static final class NoopInstanceLock implements com.starflow.bootstrap.InstanceLock {
        @Override
        public com.starflow.application.result.Result<Void> acquire() {
            return new com.starflow.application.result.Result.Success<>(null);
        }

        @Override
        public boolean isHeld() {
            return true;
        }

        @Override
        public void close() {
        }
    }

    private static final class MemoryRepository implements DataRepository {
        private AppData data;

        private MemoryRepository(AppData data) {
            this.data = data;
        }

        @Override
        public LoadResult load() {
            return new LoadResult(data, LoadResult.Source.MAIN);
        }

        @Override
        public SaveResult saveSnapshot(AppData candidate) {
            data = candidate;
            return SaveResult.success();
        }

        @Override
        public LoadResult recoverBackup() {
            throw new UnsupportedOperationException();
        }
    }

    private static final class BlockingBillService implements BillService {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        @Override
        public Result<CommandSuccess<Bill>> create(CreateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Bill>> update(UpdateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
            started.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release bill deletion");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("bill deletion interrupted", exception);
            }
            return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "test write failure");
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            throw new UnsupportedOperationException();
        }
    }
}