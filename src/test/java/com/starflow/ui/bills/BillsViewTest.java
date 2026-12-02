package com.starflow.ui.bills;

import java.awt.Component;
import java.awt.Container;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JComboBox;
import javax.swing.SwingUtilities;
import javax.swing.JTable;
import javax.swing.JTextField;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Tag;
import com.starflow.support.DomainFixtures;
import com.starflow.ui.UiState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillsViewTest {
    @Test
    void defaultsToMonthAndConfiguredAnchorDate() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        BillsPageState state = onEdt(view::captureState);
        assertEquals(ViewMode.MONTH, state.granularityOverride());
        assertEquals(DomainFixtures.NOW.toLocalDate(), state.anchorDate());
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void keepsPeriodFilterSelectionAndListPositionInReturnState() {
        Bill bill = DomainFixtures.bill();
        AppSnapshot snapshot = snapshot(List.of(bill));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        assertEquals(UiState.READY, onEdt(view::state));
        assertTrue(onEdt(view::rowCountForTest) >= 1);
        assertTrue(onEdt(view::periodSummaryForTest).contains("结余")
                || onEdt(view::periodSummaryForTest).contains("尚未加载"));
        assertTrue(onEdt(view::selectionTotalForTest).contains("结余")
                || onEdt(view::selectionTotalForTest).contains("尚未加载"));

        BillsPageState desired = new BillsPageState(null, ViewMode.YEAR, LocalDate.of(2026, 11, 19),
                new com.starflow.application.query.BillQuery(
                        java.util.Set.of(BillType.INCOME),
                        java.util.Set.of(DomainFixtures.category().id()),
                        java.util.Set.of(DomainFixtures.tag().id()), "午餐", null),
                com.starflow.application.query.BillSortKey.OCCURRED_DESC,
                com.starflow.application.statistics.SelectionState.none(), 0,
                DomainFixtures.bill().id());
        onEdt(() -> {
            view.restoreState(desired);
            return null;
        });

        BillsPageState restored = onEdt(view::captureState);
        assertEquals(desired.granularityOverride(), restored.granularityOverride());
        assertEquals(desired.anchorDate(), restored.anchorDate());
        assertEquals(desired.query(), restored.query());
        assertEquals(desired.sortKey(), restored.sortKey());
        assertNull(restored.selectedBillId());
        onEdt(() -> {
            view.showSavedButNotVisible(bill);
            return null;
        });
        assertTrue(onEdt(view::statusTextForTest).contains("不可见"));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void emptySnapshotShowsExplicitEmptyStateWithoutFakeTotals() {
        AppSnapshot snapshot = snapshot(List.of());
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        assertEquals(UiState.EMPTY, onEdt(view::state));
        assertTrue(onEdt(view::emptyTextForTest).contains("当前周期还没有账单"));
        assertTrue(onEdt(view::periodSummaryForTest).contains("收入"));
        assertTrue(onEdt(view::periodSummaryForTest).contains("0.00"));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void refreshKeepsEverySelectedTagFilter() {
        Tag second = tag("B标签");
        Tag third = tag("C标签");
        List<Tag> tags = List.of(DomainFixtures.tag(), second, third);
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()), tags);
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));
        BillsPageState desired = new BillsPageState(null, ViewMode.MONTH,
                DomainFixtures.NOW.toLocalDate(),
                new com.starflow.application.query.BillQuery(
                        java.util.Set.of(), java.util.Set.of(), java.util.Set.of(second.id(), third.id()),
                        "", null),
                com.starflow.application.query.BillSortKey.OCCURRED_DESC,
                com.starflow.application.statistics.SelectionState.none(), -1, null);

        onEdt(() -> {
            view.restoreState(desired);
            view.refresh();
            return null;
        });

        List<UUID> restoredTags = onEdt(() -> List.copyOf(view.captureState().query().tagIds()));
        assertEquals(2, restoredTags.size());
        assertTrue(restoredTags.contains(second.id()));
        assertTrue(restoredTags.contains(third.id()));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void rendersDateOnlyBillsWithoutInventingMidnightTime() {
        Bill dateOnly = new Bill(UUID.randomUUID(), UUID.randomUUID(), 100L, BillType.EXPENSE,
                DomainFixtures.zeroTime(), TimePrecision.DATE, "date only",
                DomainFixtures.defaultCategory().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = snapshot(List.of(dateOnly, DomainFixtures.bill()));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        JTable table = onEdt(() -> table(view));
        assertEquals(2, table.getRowCount());
        List<String> labels = new ArrayList<>();
        for (int row = 0; row < table.getRowCount(); row++) {
            labels.add((String) table.getValueAt(row, 0));
        }
        assertTrue(labels.contains("2026-11-18"));
        assertTrue(labels.contains("2026-11-18 12:10"));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void changingAFilterClearsTheSelectedBillRow() {
        Bill first = DomainFixtures.bill();
        Bill second = DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                DomainFixtures.NOW.minusDays(1));
        AppSnapshot snapshot = snapshot(List.of(first, second), List.of(DomainFixtures.tag()));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        onEdt(() -> {
            view.selectRowForTest(1);
            return null;
        });
        assertEquals(1, onEdt(() -> table(view).getSelectedRow()));

        onEdt(() -> {
            typeFilter(view).setSelectedIndex(1);
            return null;
        });

        assertEquals(-1, onEdt(() -> table(view).getSelectedRow()));
        assertTrue(onEdt(view::selectionTotalForTest).contains("结余")
                || onEdt(view::selectionTotalForTest).contains("尚未加载"));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void typeFilterRecomputesVisibleBillsInsteadOfOnlyChangingStatus() {
        Bill expense = DomainFixtures.bill();
        Bill income = new Bill(UUID.randomUUID(), UUID.randomUUID(), 5000L, BillType.INCOME,
                DomainFixtures.NOW.minusDays(1), TimePrecision.SECOND, "工资",
                DomainFixtures.defaultCategory().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = snapshot(List.of(expense, income));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        assertTrue(onEdt(view::rowCountForTest) >= 2);
        onEdt(() -> {
            selectType(view, "收入");
            return null;
        });

        assertEquals(BillType.INCOME, onEdt(view::captureState).query().types().iterator().next());
        assertEquals(1, onEdt(view::rowCountForTest));
        assertEquals(BillType.INCOME, onEdt(() -> table(view).getValueAt(0, 1)));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void noMatchingFilterShowsFilterEmptyStateAndZeroResult() {
        Bill expense = DomainFixtures.bill();
        AppSnapshot snapshot = snapshot(List.of(expense));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, new com.starflow.application.query.DefaultQueryService(), new com.starflow.application.statistics.DefaultStatisticsService(new com.starflow.application.query.DefaultQueryService())));

        onEdt(() -> {
            selectType(view, "收入");
            keywordFilter(view).setText("绝对不会匹配的用途");
            view.refresh();
            return null;
        });

        assertEquals(UiState.EMPTY, onEdt(view::state));
        assertTrue(onEdt(view::rowCountForTest) == 0);
        assertFalse(onEdt(view::emptyTextForTest).isEmpty());
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void outerRangeAndSelectionConstrainListAndRoundTripThroughState() {
        Bill november = DomainFixtures.bill();
        Bill october = new Bill(UUID.randomUUID(), UUID.randomUUID(), 700L, BillType.EXPENSE,
                LocalDate.of(2026, 10, 1).atTime(9, 0), TimePrecision.SECOND, "十月账单",
                DomainFixtures.defaultCategory().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = snapshot(List.of(november, october));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { },
                new com.starflow.application.query.DefaultQueryService(),
                new com.starflow.application.statistics.DefaultStatisticsService(
                        new com.starflow.application.query.DefaultQueryService())));
        com.starflow.domain.statistics.DateRange novemberRange =
                new com.starflow.domain.statistics.DateRange(
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1));
        com.starflow.application.statistics.SelectionState daySelection =
                new com.starflow.application.statistics.SelectionState.Day(LocalDate.of(2026, 11, 18));
        BillsPageState desired = new BillsPageState(novemberRange, ViewMode.MONTH,
                LocalDate.of(2026, 11, 18), com.starflow.application.query.BillQuery.none(),
                com.starflow.application.query.BillSortKey.OCCURRED_DESC, daySelection, 0, null);

        onEdt(() -> {
            view.restoreState(desired);
            return null;
        });

        assertEquals(1, onEdt(view::rowCountForTest));
        BillsPageState captured = onEdt(view::captureState);
        assertEquals(novemberRange, captured.outerRange());
        assertEquals(daySelection, captured.selection());
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    private static AppSnapshot snapshot(List<Bill> bills) {
        return snapshot(bills, List.of(DomainFixtures.tag()));
    }

    private static AppSnapshot snapshot(List<Bill> bills, List<Tag> tags) {
        AppData data = DomainFixtures.appData(DomainFixtures.category(), bills,
                tags, List.of(), DomainFixtures.settings());
        return new AppSnapshot(1, data, DomainFixtures.CLOCK);
    }

    private static Tag tag(String name) {
        return new Tag(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                name, "#65846A", true, DomainFixtures.NOW, DomainFixtures.NOW);
    }

    private static JTable table(Container container) {
        List<JTable> tables = new ArrayList<>();
        collect(container, JTable.class, tables);
        assertFalse(tables.isEmpty());
        return tables.get(0);
    }

    private static void selectType(Container container, String label) {
        JComboBox<?> combo = typeFilter(container);
        for (int index = 0; index < combo.getItemCount(); index++) {
            if (label.equals(combo.getItemAt(index).toString())) {
                combo.setSelectedIndex(index);
                return;
            }
        }
        throw new AssertionError("Type option not found: " + label);
    }

    private static JTextField keywordFilter(Container container) {
        List<JTextField> fields = new ArrayList<>();
        collect(container, JTextField.class, fields);
        for (JTextField field : fields) {
            if (field.getColumns() == 14) {
                return field;
            }
        }
        throw new AssertionError("Keyword filter field not found");
    }

    private static JComboBox<?> typeFilter(Container container) {
        List<JComboBox> combos = new ArrayList<>();
        collect(container, JComboBox.class, combos);
        for (JComboBox combo : combos) {
            if (combo.getItemCount() > 0
                    && "TypeFilter".equals(combo.getItemAt(0).getClass().getSimpleName())) {
                return combo;
            }
        }
        throw new AssertionError("TypeFilter combo not found");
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