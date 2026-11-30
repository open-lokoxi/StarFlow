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
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillsViewTest {
    @Test
    void defaultsToMonthAndConfiguredAnchorDate() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));

        BillsView.BillsPageState state = onEdt(view::captureState);
        assertEquals(ViewMode.MONTH, state.periodMode());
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
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));

        assertEquals(UiState.READY, onEdt(view::state));
        assertEquals(1, onEdt(view::rowCountForTest));
        assertTrue(onEdt(view::periodSummaryForTest).contains("等待"));
        assertTrue(onEdt(view::selectionTotalForTest).contains("等待"));

        BillsView.BillsPageState desired = new BillsView.BillsPageState(
                ViewMode.YEAR, LocalDate.of(2026, 11, 19), BillType.INCOME,
                DomainFixtures.category().id(), List.of(DomainFixtures.tag().id()),
                "午餐", 0);
        onEdt(() -> {
            view.restoreState(desired);
            return null;
        });

        assertEquals(desired, onEdt(view::captureState));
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
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));

        assertEquals(UiState.EMPTY, onEdt(view::state));
        assertTrue(onEdt(view::emptyTextForTest).contains("当前周期无账单"));
        assertTrue(onEdt(view::periodSummaryForTest).contains("等待"));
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
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));
        BillsView.BillsPageState desired = new BillsView.BillsPageState(
                ViewMode.MONTH, DomainFixtures.NOW.toLocalDate(), null, null,
                List.of(second.id(), third.id()), "", -1);

        onEdt(() -> {
            view.restoreState(desired);
            view.refresh();
            return null;
        });

        List<UUID> restoredTags = onEdt(() -> view.captureState().tagIds());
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
                DomainFixtures.category().id(), List.of(), PaymentMethod.CASH, "",
                BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = snapshot(List.of(dateOnly, DomainFixtures.bill()));
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));

        assertEquals("2026-11-18", onEdt(() -> table(view).getValueAt(0, 0)));
        assertEquals("2026-11-18 12:10", onEdt(() -> table(view).getValueAt(1, 0)));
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
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }));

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
        assertEquals("选中范围合计：等待查询服务", onEdt(view::selectionTotalForTest));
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
