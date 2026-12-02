package com.starflow.ui.metadata;

import java.awt.Component;
import java.awt.Container;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.AbstractButton;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.metadata.CategoryUsage;
import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.application.metadata.ReferenceBillView;
import com.starflow.application.metadata.TagUsage;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Tag;
import com.starflow.support.DomainFixtures;
import com.starflow.ui.UiState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReferenceCleanupViewTest {
    @Test
    void singleSelectionBuildsOneReferenceEntryAndStaleSnapshotIsNotReplayed() throws Exception {
        UUID disabledTagId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
        UUID billId = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
        Tag disabledTag = new Tag(disabledTagId, "已停用标签", "#65846A", false,
                DomainFixtures.NOW, DomainFixtures.NOW);
        ReferenceBillView bill = new ReferenceBillView(billId,
                LocalDateTime.of(2026, 11, 18, 12, 10), BillType.EXPENSE, 1230,
                "校园午餐", DomainFixtures.category().id(), DomainFixtures.category().name(),
                List.of(disabledTagId), List.of(disabledTag.name()));
        DisabledReferenceReport report = new DisabledReferenceReport(
                List.of(bill), Set.of(), Set.of(disabledTagId));
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(DomainFixtures.category(), DomainFixtures.defaultCategory()),
                List.of(disabledTag), List.of(),
                DomainFixtures.settings());
        AppSnapshot snapshot = new AppSnapshot(8, data, DomainFixtures.CLOCK);
        RecordingBillService billService = new RecordingBillService();
        MetadataUsageService usageService = new FixedUsageService(report);
        ReferenceCleanupView view = onEdt(() -> new ReferenceCleanupView(
                () -> snapshot, usageService, billService));

        assertEquals(1, onEdt(view::rowCountForTest));
        onEdt(() -> {
            view.selectRowsForTest(0);
            return null;
        });
        onEdt(() -> {
            view.submitSelected(false);
            return null;
        });
        waitUntil(() -> !onEdt(view::isBusyForTest));
        assertEquals(1, billService.calls);
        UpdateBillReferencesCommand command = billService.lastCommand;
        assertEquals(8, command.baseRevision());
        assertEquals(1, command.entries().size());
        assertEquals(billId, command.entries().get(0).billId());
        assertEquals(DomainFixtures.category().id(), command.entries().get(0).categoryId());
        assertTrue(command.entries().get(0).tagIds().isEmpty());
        assertTrue(onEdt(view::statusTextForTest).contains("不会自动重放"));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void failedRefreshClearsStaleReportAndDisablesCleanupActions() {
        CleanupFixture fixture = fixture();
        FixedUsageService usageService = new FixedUsageService(fixture.report());
        ReferenceCleanupView view = onEdt(() -> new ReferenceCleanupView(
                () -> fixture.snapshot(), usageService, new RecordingBillService()));

        assertEquals(1, onEdt(view::rowCountForTest));
        usageService.failure = new IllegalStateException("read failed");
        onEdt(() -> {
            view.refreshReport();
            return null;
        });

        assertTrue(onEdt(view::report).isEmpty());
        assertEquals(0, onEdt(view::rowCountForTest));
        assertEquals(UiState.ERROR, onEdt(view::state));
        assertTrue(onEdt(view::statusTextForTest).contains("读取失效引用失败"));
        assertFalse(onEdt(() -> button(view, "清理所选单笔").isEnabled()));
        assertFalse(onEdt(() -> button(view, "批量清理（最多500）").isEnabled()));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void closeRequestIsBlockedWhileReferenceUpdateIsBusy() throws Exception {
        CleanupFixture fixture = fixture();
        BlockingBillService billService = new BlockingBillService();
        ReferenceCleanupView view = onEdt(() -> new ReferenceCleanupView(
                () -> fixture.snapshot(), new FixedUsageService(fixture.report()), billService));

        onEdt(() -> {
            view.selectRowsForTest(0);
            view.submitSelected(false);
            return null;
        });
        assertTrue(billService.started.await(5, TimeUnit.SECONDS));

        assertFalse(onEdt(view::requestClose));
        assertTrue(onEdt(view::isBusyForTest));
        assertTrue(onEdt(view::statusTextForTest).contains("不能关闭"));

        billService.release.countDown();
        waitUntil(() -> !onEdt(view::isBusyForTest));
        assertTrue(onEdt(view::requestClose));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    private static CleanupFixture fixture() {
        UUID disabledTagId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
        UUID billId = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
        Tag disabledTag = new Tag(disabledTagId, "已停用标签", "#65846A", false,
                DomainFixtures.NOW, DomainFixtures.NOW);
        ReferenceBillView bill = new ReferenceBillView(billId,
                LocalDateTime.of(2026, 11, 18, 12, 10), BillType.EXPENSE, 1230,
                "校园午餐", DomainFixtures.category().id(), DomainFixtures.category().name(),
                List.of(disabledTagId), List.of(disabledTag.name()));
        DisabledReferenceReport report = new DisabledReferenceReport(
                List.of(bill), Set.of(), Set.of(disabledTagId));
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(DomainFixtures.category(), DomainFixtures.defaultCategory()),
                List.of(disabledTag), List.of(),
                DomainFixtures.settings());
        return new CleanupFixture(report, new AppSnapshot(8, data, DomainFixtures.CLOCK));
    }

    private record CleanupFixture(DisabledReferenceReport report, AppSnapshot snapshot) {
    }

    private static final class FixedUsageService implements MetadataUsageService {
        private final DisabledReferenceReport report;
        private RuntimeException failure;

        private FixedUsageService(DisabledReferenceReport report) {
            this.report = report;
        }

        @Override
        public CategoryUsage categoryUsage(UUID categoryId) {
            return null;
        }

        @Override
        public TagUsage tagUsage(UUID tagId) {
            return null;
        }

        @Override
        public java.util.Map<UUID, Integer> allCategoryUsageCounts() {
            return java.util.Map.of();
        }

        @Override
        public java.util.Map<UUID, Integer> allTagUsageCounts() {
            return java.util.Map.of();
        }

        public DisabledReferenceReport disabledReferenceReport() {
            if (failure != null) {
                throw failure;
            }
            return report;
        }
    }

    private static final class BlockingBillService implements BillService {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        @Override
        public Result<CommandSuccess<com.starflow.domain.model.Bill>> create(
                CreateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<com.starflow.domain.model.Bill>> update(
                UpdateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            started.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release reference update");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("reference update interrupted", exception);
            }
            return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "test write failure");
        }
    }

    private static final class RecordingBillService implements BillService {
        private int calls;
        private UpdateBillReferencesCommand lastCommand;

        @Override
        public Result<CommandSuccess<com.starflow.domain.model.Bill>> create(
                CreateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<com.starflow.domain.model.Bill>> update(
                UpdateBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            calls++;
            lastCommand = command;
            return Result.Failure.of(ErrorCode.STALE_SNAPSHOT, "快照已经变化。");
        }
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
}
