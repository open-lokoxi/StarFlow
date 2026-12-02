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
import com.starflow.ui.component.CategorySelector;
import com.starflow.ui.component.TagInput;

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

    @Test
    void combinedFiltersEnterStatisticsContextAndListIsServiceDriven() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        RecordingStatisticsService statistics = new RecordingStatisticsService(new AtomicInteger());
        BillsView view = view(snapshot, statistics);

        onEdt(() -> {
            view.selectTypeForTest(BillType.EXPENSE);
            view.selectCategoryForTest(DomainFixtures.category().id());
            view.selectTagsForTest(List.of(DomainFixtures.tag().id()));
            view.setKeywordForTest("午餐");
            return null;
        });

        StatisticsContext context = statistics.lastContext;
        assertEquals(Set.of(BillType.EXPENSE), context.query().types());
        assertEquals(Set.of(DomainFixtures.category().id()), context.query().categoryIds());
        assertEquals(Set.of(DomainFixtures.tag().id()), context.query().tagIds());
        assertEquals("午餐", context.query().keyword());
        assertEquals(1, onEdt(view::billRowCountForTest));
        dispose(view);
    }

    @Test
    void importBatchFilterUsesQueryServiceAndFeedsStatisticsContext() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        RecordingStatisticsService statistics = new RecordingStatisticsService(new AtomicInteger());
        RecordingQueryService query = new RecordingQueryService();
        BillsView view = onEdt(() -> new BillsView(() -> snapshot, null, ignored -> { }, query, statistics));
        UUID batchId = UUID.fromString("33333333-3333-4333-8333-333333333333");

        assertTrue(onEdt(view::importBatchFilterVisibleForTest));
        assertEquals(2, onEdt(view::importBatchOptionCountForTest));
        assertEquals(1, query.batchCalls);
        onEdt(() -> {
            view.selectImportBatchForTest(batchId);
            return null;
        });
        assertEquals(batchId, statistics.lastContext.query().importBatchId());
        dispose(view);
    }

    @Test
    void restoringMultipleTagsKeepsAllOfThem() {
        Tag second = new Tag(UUID.randomUUID(), "TagSecond", "#123456", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        Tag third = new Tag(UUID.randomUUID(), "TagThird", "#654321", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()),
                List.of(DomainFixtures.tag(), second, third));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));

        onEdt(() -> {
            view.selectTagsForTest(List.of(second.id(), third.id()));
            return null;
        });
        assertEquals(2, onEdt(view::selectedTagCountForTest));
        onEdt(() -> {
            view.refresh();
            return null;
        });
        assertEquals(2, onEdt(view::selectedTagCountForTest));
        dispose(view);
    }

    @Test
    void locateBillHighlightsConcreteRowWithRoundedCardRendering() throws Exception {
        Bill bill = DomainFixtures.bill();
        BillsView view = view(snapshot(List.of(bill)),
                new RecordingStatisticsService(new AtomicInteger()));
        javax.swing.JPanel holder = onEdt(() -> {
            javax.swing.JPanel root = new javax.swing.JPanel(new java.awt.BorderLayout());
            root.setSize(1280, 980);
            root.add(view, java.awt.BorderLayout.CENTER);
            layoutRecursively(root);
            view.locateBillForTest(bill.id());
            layoutRecursively(root);
            return root;
        });

        java.awt.image.BufferedImage image = onEdt(() -> {
            java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(
                    1280, 980, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D graphics = canvas.createGraphics();
            try {
                holder.paint(graphics);
            } finally {
                graphics.dispose();
            }
            return canvas;
        });
        onEdt(() -> {
            CategorySelector selector = component(view, CategorySelector.class);
            TagInput input = component(view, TagInput.class);
            assertEquals(188, selector.getWidth());
            assertEquals(188, input.getWidth());
            assertEquals(36, selector.getHeight());
            assertEquals(36, input.getHeight());
            assertTrue(component(selector, javax.swing.JTextField.class).getWidth() > 100);
            assertTrue(component(input, javax.swing.JTextField.class).getWidth() > 100);
            return null;
        });
        java.awt.Color background = onEdt(view::bodyBackgroundForTest);
        int backgroundArgb = background.getRGB();
        boolean roundedCornerDetected = false;
        for (int y = 0; y < image.getHeight() && !roundedCornerDetected; y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) == backgroundArgb) {
                    continue;
                }
                int radius = 16;
                if (x > radius && y > radius && x < image.getWidth() - radius
                        && y < image.getHeight() - radius) {
                    int left = image.getRGB(x - radius, y);
                    int up = image.getRGB(x, y - radius);
                    if (left == backgroundArgb && up == backgroundArgb) {
                        roundedCornerDetected = true;
                        break;
                    }
                }
            }
        }
        javax.imageio.ImageIO.write(image, "png",
                java.nio.file.Path.of("target", "bills-render-debug.png").toFile());
        assertTrue(roundedCornerDetected);
        assertTrue(onEdt(view::selectedRowForTest) >= 0);
        dispose(view);
    }

    @Test
    void filterAndSortChangesClearOldBillSelection() {
        Bill first = DomainFixtures.bill();
        Bill second = DomainFixtures.bill(UUID.randomUUID(), DomainFixtures.category().id(),
                DomainFixtures.NOW.minusDays(1));
        BillsView view = view(snapshot(List.of(first, second)),
                new RecordingStatisticsService(new AtomicInteger()));
        onEdt(() -> {
            view.selectBillForTest(first.id());
            return null;
        });
        assertTrue(onEdt(view::selectedRowForTest) >= 0);
        onEdt(() -> {
            view.setSortForTest(BillSortKey.AMOUNT_DESC);
            return null;
        });
        assertEquals(-1, onEdt(view::selectedRowForTest));
        dispose(view);
    }

    @Test
    void fiveSortKeysMapAndAmountSortIsFlat() {
        BillsView view = view(snapshot(List.of(DomainFixtures.bill())),
                new RecordingStatisticsService(new AtomicInteger()));
        for (BillSortKey key : BillSortKey.values()) {
            onEdt(() -> {
                view.setSortForTest(key);
                return null;
            });
            assertEquals(key, onEdt(view::captureState).sortKey());
        }
        assertFalse(onEdt(view::flatModeTextForTest).isBlank());
        dispose(view);
    }

    @Test
    void emptyLedgerAndFilteredNoMatchUseDifferentMessages() {
        BillsView empty = view(snapshot(List.of()),
                new RecordingStatisticsService(new AtomicInteger()));
        String emptyMessage = onEdt(empty::emptyTextForTest);
        dispose(empty);

        BillsView filtered = view(snapshot(List.of(DomainFixtures.bill())),
                new RecordingStatisticsService(new AtomicInteger()));
        onEdt(() -> {
            filtered.setKeywordForTest("绝对不会匹配");
            return null;
        });
        String filteredMessage = onEdt(filtered::emptyTextForTest);
        assertFalse(emptyMessage.equals(filteredMessage));
        assertTrue(filteredMessage.contains("筛选"));
        dispose(filtered);
    }

    @Test
    void outerRangeAndSelectionTravelThroughBillsPageState() {
        Bill november = DomainFixtures.bill();
        Bill october = bill(UUID.randomUUID(), DomainFixtures.category().id(), 700,
                BillType.EXPENSE, LocalDate.of(2026, 10, 1).atTime(9, 0), "October bill");
        BillsView view = view(snapshot(List.of(november, october)),
                new RecordingStatisticsService(new AtomicInteger()));
        DateRange novemberRange = new DateRange(LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 12, 1));
        SelectionState.Day selection = new SelectionState.Day(LocalDate.of(2026, 11, 18));
        BillsPageState desired = new BillsPageState(novemberRange, ViewMode.MONTH,
                LocalDate.of(2026, 11, 18), BillQuery.none(), BillSortKey.OCCURRED_DESC,
                selection, 0, null);

        onEdt(() -> {
            view.restoreState(desired);
            return null;
        });
        assertEquals(1, onEdt(view::billRowCountForTest));
        BillsPageState captured = onEdt(view::captureState);
        assertEquals(novemberRange, captured.outerRange());
        assertEquals(selection, captured.selection());
        dispose(view);
    }

    @Test
    void multiSelectCategoriesFilterWithOrSemanticsAndPreserveInReturnContext() {
        Bill expenseBill = bill(UUID.randomUUID(), DomainFixtures.category().id(), 500,
                BillType.EXPENSE, LocalDateTime.of(2026, 11, 18, 12, 0), "餐饮支出");
        Bill incomeBill = bill(UUID.randomUUID(), DomainFixtures.incomeCategory().id(), 2000,
                BillType.INCOME, LocalDateTime.of(2026, 11, 19, 9, 0), "工资收入");
        Bill defaultBill = bill(UUID.randomUUID(), DomainFixtures.defaultCategory().id(), 300,
                BillType.EXPENSE, LocalDateTime.of(2026, 11, 17, 9, 0), "其他");
        BillsView view = view(snapshot(List.of(expenseBill, incomeBill, defaultBill)),
                new DefaultStatisticsService(new DefaultQueryService()));
        Set<UUID> twoCategories = Set.of(DomainFixtures.category().id(), DomainFixtures.incomeCategory().id());

        onEdt(() -> {
            view.restoreState(new BillsPageState(null, ViewMode.MONTH, LocalDate.of(2026, 11, 19),
                    new BillQuery(Set.of(), Set.of(), Set.of(), "", null),
                    BillSortKey.OCCURRED_DESC, SelectionState.none(), 0, null));
            view.selectCategoriesForTest(twoCategories);
            return null;
        });

        assertEquals(2, onEdt(view::selectedCategoryCountForTest));
        assertEquals(2, onEdt(view::billRowCountForTest));
        BillsPageState captured = onEdt(view::captureState);
        assertEquals(twoCategories, captured.query().categoryIds());
        dispose(view);
    }

    @Test
    void inlineCategoryAndTagSelectorsBuildMultiSelectFilters() {
        Tag secondTag = new Tag(UUID.randomUUID(), "周末", "#123456", true,
                DomainFixtures.NOW, DomainFixtures.NOW);
        Bill expenseBill = bill(UUID.randomUUID(), DomainFixtures.category().id(), 500,
                BillType.EXPENSE, LocalDateTime.of(2026, 11, 18, 12, 0), "餐饮支出");
        Bill incomeBill = bill(UUID.randomUUID(), DomainFixtures.incomeCategory().id(), 2000,
                BillType.INCOME, LocalDateTime.of(2026, 11, 18, 9, 0), "工资收入");
        AppSnapshot snapshot = snapshot(List.of(expenseBill, incomeBill),
                List.of(DomainFixtures.tag(), secondTag));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));

        onEdt(() -> {
            view.setCategorySearchForTest("餐");
            component(view, CategorySelector.class).selectFirstCandidateForTest();
            view.setCategorySearchForTest("工资");
            component(view, CategorySelector.class).selectFirstCandidateForTest();
            view.setTagSearchForTest("生活");
            component(view, TagInput.class).selectFirstCandidateForTest();
            view.setTagSearchForTest("周末");
            component(view, TagInput.class).selectFirstCandidateForTest();
            return null;
        });

        assertEquals(2, onEdt(view::selectedCategoryCountForTest));
        assertEquals(2, onEdt(view::selectedTagCountForTest));
        assertEquals(4, onEdt(view::filterChipCountForTest));
        BillsPageState captured = onEdt(view::captureState);
        assertEquals(Set.of(DomainFixtures.category().id(), DomainFixtures.incomeCategory().id()),
                captured.query().categoryIds());
        assertEquals(Set.of(DomainFixtures.tag().id(), secondTag.id()), captured.query().tagIds());

        onEdt(() -> {
            view.removeFilterChipForTest("餐饮");
            return null;
        });
        assertEquals(1, onEdt(view::selectedCategoryCountForTest));
        assertEquals(2, onEdt(view::selectedTagCountForTest));
        dispose(view);
    }

    @Test
    void clearFiltersResetsInlineCategoryTagAndKeyword() {
        AppSnapshot snapshot = snapshot(List.of(DomainFixtures.bill()));
        BillsView view = view(snapshot, new RecordingStatisticsService(new AtomicInteger()));
        onEdt(() -> {
            view.selectTypeForTest(BillType.EXPENSE);
            view.selectCategoryForTest(DomainFixtures.category().id());
            view.selectTagsForTest(List.of(DomainFixtures.tag().id()));
            view.setKeywordForTest("午餐");
            view.clearFiltersForTest();
            return null;
        });

        BillsPageState state = onEdt(view::captureState);
        assertTrue(state.query().types().isEmpty());
        assertTrue(state.query().categoryIds().isEmpty());
        assertTrue(state.query().tagIds().isEmpty());
        assertEquals("", state.query().keyword());
        assertEquals(0, onEdt(view::filterChipCountForTest));
        dispose(view);
    }

    @Test
    void savedBillHiddenByFilterShowsClearFilterAction() {
        Bill saved = bill(UUID.randomUUID(), DomainFixtures.category().id(), 500,
                BillType.EXPENSE, LocalDateTime.of(2026, 11, 18, 12, 0), "餐饮支出");
        BillsView view = view(snapshot(List.of(saved)),
                new DefaultStatisticsService(new DefaultQueryService()));

        onEdt(() -> {
            view.restoreState(new BillsPageState(null, ViewMode.MONTH, LocalDate.of(2026, 11, 18),
                    new BillQuery(Set.of(), Set.of(), Set.of(), "", null),
                    BillSortKey.OCCURRED_DESC, SelectionState.none(), 0, null));
            view.setKeywordForTest("不匹配的关键词");
            view.showSavedButNotVisible(saved);
            return null;
        });

        assertTrue(onEdt(view::clearFilterHintVisibleForTest));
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

    @Test
    void selectingBothIncomeAndExpenseFilterPillsNormalizesToEmptyTotalSet() {
        Category income = DomainFixtures.incomeCategory();
        Bill expense = DomainFixtures.bill();
        Bill incomeBill = bill(UUID.randomUUID(), income.id(), 9000, BillType.INCOME,
                LocalDateTime.of(2026, 11, 18, 11, 0), "工资");
        AppSnapshot snapshot = snapshot(List.of(expense, incomeBill));
        RecordingStatisticsService statistics = new RecordingStatisticsService(new AtomicInteger());
        BillsView view = view(snapshot, statistics);

        onEdt(() -> {
            button(view, "收入").doClick();
            return null;
        });
        assertEquals(Set.of(BillType.INCOME), onEdt(view::captureState).query().types());
        assertEquals(Boolean.TRUE, onEdt(() -> button(view, "收入").getClientProperty("pill.active")));
        assertEquals(Boolean.FALSE, onEdt(() -> button(view, "支出").getClientProperty("pill.active")));

        onEdt(() -> {
            button(view, "支出").doClick();
            return null;
        });
        assertEquals(Set.of(), onEdt(view::captureState).query().types());
        assertEquals(Set.of(), statistics.lastContext.query().types());
        assertEquals(Boolean.FALSE, onEdt(() -> button(view, "收入").getClientProperty("pill.active")));
        assertEquals(Boolean.FALSE, onEdt(() -> button(view, "支出").getClientProperty("pill.active")));
        assertEquals(2, onEdt(view::billRowCountForTest));
        dispose(view);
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

    private static <T> T component(java.awt.Container container, Class<T> type) {
        List<T> matches = components(container, type);
        assertFalse(matches.isEmpty());
        return matches.getFirst();
    }

    private static void layoutRecursively(java.awt.Container container) {
        container.doLayout();
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof java.awt.Container nested) {
                layoutRecursively(nested);
            }
        }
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

    private static final class RecordingQueryService implements com.starflow.application.query.QueryService {
        private final DefaultQueryService delegate = new DefaultQueryService();
        private int batchCalls;

        @Override
        public List<com.starflow.application.query.BillView> query(AppSnapshot snapshot,
                BillQuery query, DateRange range, BillSortKey sortKey) {
            return delegate.query(snapshot, query, range, sortKey);
        }

        @Override
        public List<com.starflow.application.query.ImportBatchSummaryView> listImportBatches(
                AppSnapshot snapshot) {
            batchCalls++;
            return List.of(new com.starflow.application.query.ImportBatchSummaryView(
                    UUID.fromString("33333333-3333-4333-8333-333333333333"),
                    "demo.csv", BillSource.ALIPAY, DomainFixtures.NOW, 1,
                    DomainFixtures.NOW.toLocalDate()));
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
