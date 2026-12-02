package com.starflow.ui.bills;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.AbstractButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.query.DefaultQueryService;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.Result;
import com.starflow.application.statistics.DefaultStatisticsService;
import com.starflow.application.statistics.EntryOverviewView;
import com.starflow.application.statistics.SelectionState;
import com.starflow.application.statistics.StatisticsContext;
import com.starflow.application.statistics.StatisticsService;
import com.starflow.application.statistics.StatisticsView;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.statistics.DateRange;
import com.starflow.support.DomainFixtures;
import com.starflow.ui.UiState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillsViewTest {
    @Test
    void defaultsToConfiguredPeriodAndUsesStatisticsService() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        AtomicInteger calls = new AtomicInteger();
        StatisticsService statistics = new RecordingStatisticsService(calls);
        BillsView view = view(snapshot, statistics);

        BillsPageState state = onEdt(view::captureState);
        assertEquals(ViewMode.MONTH, state.granularityOverride());
        assertEquals(DomainFixtures.NOW.toLocalDate(), state.anchorDate());
        assertTrue(calls.get() > 0);
        assertTrue(onEdt(view::periodSummaryForTest).contains("结余"));
        dispose(view);
    }

    @Test
    void restoresFrozenPageStateWithoutDroppingFilters() {
        Bill bill = DomainFixtures.bill();
        AppSnapshot snapshot = snapshot(List.of(bill));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));
        BillsPageState desired = new BillsPageState(null, ViewMode.YEAR,
                LocalDate.of(2026, 11, 19),
                new BillQuery(Set.of(BillType.EXPENSE),
                        Set.of(DomainFixtures.category().id()),
                        Set.of(DomainFixtures.tag().id()), "午餐", null),
                BillSortKey.AMOUNT_DESC, SelectionState.none(), 0, null);

        onEdt(() -> {
            view.restoreState(desired);
            return null;
        });

        BillsPageState restored = onEdt(view::captureState);
        assertEquals(desired.outerRange(), restored.outerRange());
        assertEquals(desired.granularityOverride(), restored.granularityOverride());
        assertEquals(desired.anchorDate(), restored.anchorDate());
        assertEquals(desired.query(), restored.query());
        assertEquals(desired.sortKey(), restored.sortKey());
        dispose(view);
    }

    @Test
    void typeButtonsShareOneMultiSelectQueryAndRefreshThroughService() {
        Category income = DomainFixtures.incomeCategory();
        Bill expense = DomainFixtures.bill();
        Bill incomeBill = bill(UUID.randomUUID(), income.id(), 9000, BillType.INCOME,
                LocalDateTime.of(2026, 11, 18, 11, 0), "工资");
        AppSnapshot snapshot = snapshot(List.of(expense, incomeBill));
        RecordingStatisticsService statistics = new RecordingStatisticsService(new AtomicInteger());
        BillsView view = view(snapshot, statistics);

        onEdt(() -> {
            button(view, "收").doClick();
            return null;
        });
        assertEquals(Set.of(BillType.INCOME), onEdt(view::captureState).query().types());
        assertEquals(BillType.INCOME, statistics.lastContext.query().types().iterator().next());
        assertEquals(1, onEdt(view::billRowCountForTest));
        dispose(view);
    }

    @Test
    void dateGroupsRenderHeadersAndPageRailInsteadOfListScrollbar() {
        Bill first = DomainFixtures.bill();
        Bill second = DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                DomainFixtures.NOW.minusDays(1));
        AppSnapshot snapshot = snapshot(List.of(first, second));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));

        assertTrue(onEdt(view::rowCountForTest) > onEdt(view::billRowCountForTest));
        assertTrue(onEdt(view::dateRailItemCountForTest) > 0);
        dispose(view);
    }

    @Test
    void emptySnapshotUsesExplicitEmptyStateAndZeroStatistics() {
        AppSnapshot snapshot = snapshot(List.of());
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));

        assertEquals(UiState.EMPTY, onEdt(view::state));
        assertTrue(onEdt(view::emptyTextForTest).contains("当前周期还没有账单"));
        assertTrue(onEdt(view::selectionTotalForTest).contains("结余"));
        dispose(view);
    }

    @Test
    void keywordAndTypeArePassedTogetherToStatisticsService() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        RecordingStatisticsService statistics = new RecordingStatisticsService(new AtomicInteger());
        BillsView view = view(snapshot, statistics);

        onEdt(() -> {
            button(view, "支").doClick();
            return null;
        });
        assertEquals(Set.of(BillType.EXPENSE), onEdt(view::captureState).query().types());
        assertEquals(Set.of(BillType.EXPENSE), statistics.lastContext.query().types());
        dispose(view);
    }

    @Test
    void statisticsFailureKeepsPageInErrorStateAndOffersRetryText() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        StatisticsService failing = new StatisticsService() {
            @Override
            public StatisticsView calculate(AppSnapshot ignored, StatisticsContext context, LocalDate today) {
                throw new IllegalStateException("query failed");
            }

            @Override
            public EntryOverviewView calculateEntryOverview(AppSnapshot ignored, LocalDate today, int limit) {
                throw new UnsupportedOperationException();
            }
        };
        BillsView view = view(snapshot, failing);
        assertEquals(UiState.ERROR, onEdt(view::state));
        assertTrue(onEdt(view::emptyTextForTest).contains("查询失败"));
        dispose(view);
    }

    @Test
    void rendersDateOnlyBillsWithoutInventingMidnightTime() {
        Bill dateOnly = bill(UUID.randomUUID(), DomainFixtures.category().id(), 100L,
                BillType.EXPENSE, DomainFixtures.zeroTime(), "date only");
        dateOnly = new Bill(dateOnly.id(), dateOnly.submissionId(), dateOnly.amountCent(),
                dateOnly.type(), dateOnly.occurredAt(), TimePrecision.DATE,
                dateOnly.merchantOrPurpose(), dateOnly.categoryId(), dateOnly.tagIds(),
                dateOnly.paymentMethod(), dateOnly.note(), dateOnly.source(), null, null,
                dateOnly.createdAt(), dateOnly.updatedAt());
        AppSnapshot snapshot = snapshot(List.of(dateOnly, DomainFixtures.bill()));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));

        JTable table = table(view);
        boolean foundDateOnly = false;
        for (int row = 0; row < table.getRowCount(); row++) {
            Object value = table.getValueAt(row, 0);
            if ("2026-11-18".equals(value)) {
                foundDateOnly = true;
            }
        }
        assertTrue(foundDateOnly);
        dispose(view);
    }

    @Test
    void deleteRefreshesAndRemovesEmptyDateGroup() {
        Bill first = DomainFixtures.bill();
        Bill second = DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                DomainFixtures.NOW.minusDays(1));
        java.util.concurrent.atomic.AtomicReference<AppSnapshot> current =
                new java.util.concurrent.atomic.AtomicReference<>(snapshot(List.of(first, second)));
        DeletingBillService bills = new DeletingBillService(current, second.id());
        BillsView view = onEdt(() -> new BillsView(current::get, bills, ignored -> { },
                new DefaultQueryService(), new RecordingStatisticsService(new AtomicInteger())));

        onEdt(() -> {
            view.deleteBill(second, true);
            return null;
        });
        waitUntil(() -> onEdt(() -> !view.hasPendingWrite()));
        assertEquals(1, onEdt(view::billRowCountForTest));
        dispose(view);
    }

    private static void waitUntil(Callable<Boolean> condition) {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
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
        throw new AssertionError("condition not met");
    }

    private static BillsView view(AppSnapshot snapshot, StatisticsService statistics) {
        return onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { },
                new DefaultQueryService(), statistics));
    }

    private static void dispose(BillsView view) {
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    private static AppSnapshot snapshot(List<Bill> bills) {
        return snapshot(bills, List.of(DomainFixtures.tag()));
    }

    private static AppSnapshot snapshot(List<Bill> bills, List<Tag> tags) {
        Category expense = DomainFixtures.category();
        Category income = DomainFixtures.incomeCategory();
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, bills,
                List.of(DomainFixtures.defaultCategory(), expense, income), tags, List.of(),
                DomainFixtures.settings());
        return new AppSnapshot(1, data, DomainFixtures.CLOCK);
    }

    private static Bill bill(UUID id, UUID categoryId, long amount, BillType type,
                             LocalDateTime occurredAt, String purpose) {
        return new Bill(id, UUID.randomUUID(), amount, type, occurredAt, TimePrecision.SECOND,
                purpose, categoryId, List.of(), PaymentMethod.WECHAT, "", BillSource.MANUAL,
                null, null, DomainFixtures.NOW, DomainFixtures.NOW);
    }

    private static AbstractButton button(java.awt.Container container, String text) {
        for (javax.swing.AbstractButton button : components(container,
                javax.swing.AbstractButton.class)) {
            if (text.equals(button.getText())) {
                return button;
            }
        }
        throw new AssertionError("button not found: " + text);
    }

    private static JTable table(java.awt.Container container) {
        List<JTable> tables = components(container, JTable.class);
        assertFalse(tables.isEmpty());
        return tables.getFirst();
    }

    private static <T> List<T> components(java.awt.Container container, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (java.awt.Component child : container.getComponents()) {
            if (type.isInstance(child)) {
                matches.add(type.cast(child));
            }
            if (child instanceof java.awt.Container nested) {
                matches.addAll(components(nested, type));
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

    private static final class DeletingBillService implements BillService {
        private final java.util.concurrent.atomic.AtomicReference<AppSnapshot> current;
        private final UUID deleteId;

        private DeletingBillService(java.util.concurrent.atomic.AtomicReference<AppSnapshot> current,
                                    UUID deleteId) {
            this.current = current;
            this.deleteId = deleteId;
        }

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
            AppSnapshot before = current.get();
            List<Bill> remaining = before.data().bills().stream()
                    .filter(bill -> !bill.id().equals(deleteId)).toList();
            AppData data = new AppData(before.data().schemaVersion(), before.data().savedAt(),
                    remaining, before.data().categories(), before.data().tags(),
                    before.data().importBatches(), before.data().settings());
            current.set(new AppSnapshot(before.revision() + 1, data, DomainFixtures.CLOCK));
            return new Result.Success<>(CommandSuccess.committed(null, before.revision() + 1, List.of()));
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RecordingStatisticsService implements StatisticsService {
        private final AtomicInteger calls;
        private final StatisticsService delegate = new DefaultStatisticsService(new DefaultQueryService());
        private StatisticsContext lastContext;

        private RecordingStatisticsService(AtomicInteger calls) {
            this.calls = calls;
        }

        @Override
        public StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context, LocalDate today) {
            calls.incrementAndGet();
            lastContext = context;
            return delegate.calculate(snapshot, context, today);
        }

        @Override
        public EntryOverviewView calculateEntryOverview(AppSnapshot snapshot, LocalDate today, int limit) {
            return delegate.calculateEntryOverview(snapshot, today, limit);
        }
    }
}
