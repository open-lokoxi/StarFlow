package com.starflow.ui.metadata;

import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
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
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.metadata.CategoryUsage;
import com.starflow.application.metadata.CreateCategoryCommand;
import com.starflow.application.metadata.CreateTagCommand;
import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.DeleteCategoryCommand;
import com.starflow.application.metadata.DeleteTagCommand;
import com.starflow.application.metadata.MetadataService;
import com.starflow.application.metadata.MetadataUsageService;
import com.starflow.application.metadata.ReferenceBillView;
import com.starflow.application.metadata.SetCategoryEnabledCommand;
import com.starflow.application.metadata.SetDefaultCategoriesCommand;
import com.starflow.application.metadata.SetTagEnabledCommand;
import com.starflow.application.metadata.TagUsage;
import com.starflow.application.metadata.UpdateCategoryCommand;
import com.starflow.application.metadata.UpdateTagCommand;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.support.DomainFixtures;
import com.starflow.ui.UiState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MetadataSettingsViewTest {
    @Test
    void sortsCategoriesAndTagsByDisplayNameNotSortOrder() {
        Category defaultCategory = DomainFixtures.defaultCategory();
        List<Category> categories = List.of(
                category("C分类", 0), category("A分类", 9), category("B分类", 4),
                defaultCategory);
        List<Tag> tags = List.of(tag("C标签", 0), tag("A标签", 9), tag("B标签", 4));
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(), categories,
                tags, List.of(), DomainFixtures.settings()), DomainFixtures.CLOCK);
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, null, null, () -> { }));

        List<String> expectedCategories = categories.stream()
                .sorted(DisplayNameOrder.comparator(Category::name, Category::id))
                .map(Category::name).toList();
        List<String> expectedTags = tags.stream()
                .sorted(DisplayNameOrder.comparator(Tag::name, Tag::id))
                .map(Tag::name).toList();

        assertEquals(expectedCategories, onEdt(view::categoryNamesForTest));
        assertEquals(expectedTags, onEdt(view::tagNamesForTest));
        assertEquals(UiState.READY, onEdt(view::state));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void resolvesSeparateDefaultIncomeAndExpenseCategoriesFromSettings() {
        Category expenseDefault = category("Z支出默认", 0);
        Category incomeDefault = new Category(UUID.randomUUID(), "Z收入默认",
                CategoryScope.INCOME, "wallet", "#4D8061", true, false,
                DomainFixtures.NOW, DomainFixtures.NOW);
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(expenseDefault, incomeDefault), List.of(), List.of(),
                settingsWithDefaults(incomeDefault.id(), expenseDefault.id())),
                DomainFixtures.CLOCK);
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, null, null, () -> { }));

        assertEquals(expenseDefault.id(), onEdt(
                () -> view.defaultCategoryIdForTest(BillType.EXPENSE)));
        assertEquals(incomeDefault.id(), onEdt(
                () -> view.defaultCategoryIdForTest(BillType.INCOME)));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void replacementChoicesPreferTheMatchingDefaultCategory() {
        Category alphabeticalFirst = category("A备用", 0);
        Category expenseDefault = category("Z支出默认", 1);
        Category deleted = category("要删除", 2);
        Category incomeDefault = DomainFixtures.incomeCategory();
        MetadataUsageService usage = new FixedUsageService(expenseDefault.id(), null);
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(alphabeticalFirst, expenseDefault, deleted, incomeDefault),
                List.of(), List.of(),
                settingsWithDefaults(incomeDefault.id(), expenseDefault.id())),
                DomainFixtures.CLOCK);
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, null, usage, () -> { }));

        assertEquals(expenseDefault.id(), onEdt(
                () -> view.preferredReplacementIdForTest(deleted, BillType.EXPENSE)));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void blocksDisablingAKnownDefaultCategoryBeforeCallingTheService() {
        Category defaultExpense = category("A支出默认", 0);
        Category other = category("B其他支出", 1);
        Category defaultIncome = DomainFixtures.incomeCategory();
        MetadataUsageService usage = new FixedUsageService(defaultExpense.id(), null);
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(defaultExpense, other, defaultIncome), List.of(), List.of(),
                settingsWithDefaults(defaultIncome.id(), defaultExpense.id())),
                DomainFixtures.CLOCK);
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, null, usage, () -> { }));

        onEdt(() -> {
            categoryList(view).setSelectedIndex(0);
            return null;
        });

        assertEquals(defaultExpense.id(), onEdt(
                () -> view.defaultCategoryIdForTest(BillType.EXPENSE)));
        assertTrue(onEdt(() -> String.valueOf(categoryList(view).getSelectedValue())
                .contains(defaultExpense.name())));
        onEdt(() -> {
            view.toggleSelectedCategoryForTest();
            return null;
        });

        String status = onEdt(view::statusTextForTest);
        assertTrue(status.contains("默认收入或支出分类"), status);
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void referencePanelCanExpandToShowEveryAffectedBill() {
        Category category = DomainFixtures.category();
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(category, DomainFixtures.defaultCategory()), List.of(), List.of(),
                DomainFixtures.settings()),
                DomainFixtures.CLOCK);
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, null, null, () -> { }));
        List<ReferenceBillView> bills = new ArrayList<>();
        for (int index = 0; index < 15; index++) {
            bills.add(new ReferenceBillView(UUID.randomUUID(),
                    LocalDateTime.of(2026, 11, 1 + index, 12, 0), BillType.EXPENSE,
                    100L + index, "受影响账单" + index, category.id(), category.name(),
                    List.of(), List.of()));
        }
        JPanel panel = onEdt(() -> view.referencePanelForTest("删除分类", bills));

        onEdt(() -> {
            button(panel, "展开账单清单").doClick();
            return null;
        });

        JList<?> list = list(panel);
        assertEquals(15, list.getModel().getSize());
        assertTrue(list.isVisible());
        assertEquals("收起账单清单", onEdt(() -> button(panel, "收起账单清单").getText()));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void blocksBackNavigationWhileMetadataWriteIsPending() throws Exception {
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(DomainFixtures.category(), DomainFixtures.defaultCategory()),
                List.of(), List.of(), DomainFixtures.settings()), DomainFixtures.CLOCK);
        BlockingMetadataService service = new BlockingMetadataService();
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, service, null, () -> { }));

        onEdt(() -> {
            view.submitCategoryCreationForTest("新分类", CategoryScope.EXPENSE, "#777777");
            return null;
        });
        assertTrue(service.started.await(5, TimeUnit.SECONDS));
        assertFalse(onEdt(() -> button(view, "返回").isEnabled()));

        service.release.countDown();
        waitUntil(() -> !onEdt(view::hasPendingWrite));
        assertTrue(onEdt(() -> button(view, "返回").isEnabled()));
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void blankCategoryNameStaysOnPageWithValidationFeedback() {
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(DomainFixtures.category(), DomainFixtures.defaultCategory()),
                List.of(), List.of(),
                DomainFixtures.settings()), DomainFixtures.CLOCK);
        RecordingMetadataService service = new RecordingMetadataService();
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, service, null, () -> { }));

        onEdt(() -> {
            view.submitCategoryCreationForTest("   ", CategoryScope.EXPENSE, "#777777");
            return null;
        });

        String status = onEdt(view::statusTextForTest);
        assertTrue(status.contains("分类输入无效"), status);
        assertTrue(status.contains("name"), status);
        assertEquals(UiState.ERROR, onEdt(view::state));
        assertEquals(0, service.createCategoryCalls);
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    @Test
    void blankTagNameStaysOnPageWithValidationFeedback() {
        AppSnapshot snapshot = new AppSnapshot(2, new AppData(
                AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, List.of(),
                List.of(DomainFixtures.category(), DomainFixtures.defaultCategory()),
                List.of(), List.of(),
                DomainFixtures.settings()), DomainFixtures.CLOCK);
        RecordingMetadataService service = new RecordingMetadataService();
        MetadataSettingsView view = onEdt(() -> new MetadataSettingsView(
                () -> snapshot, service, null, () -> { }));

        onEdt(() -> {
            view.submitTagCreationForTest("   ", "#65846A");
            return null;
        });

        String status = onEdt(view::statusTextForTest);
        assertTrue(status.contains("标签输入无效"), status);
        assertTrue(status.contains("name"), status);
        assertEquals(UiState.ERROR, onEdt(view::state));
        assertEquals(0, service.createTagCalls);
        onEdt(() -> {
            view.dispose();
            return null;
        });
    }

    private static Category category(String name, int ignoredOrder) {
        return new Category(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name,
                CategoryScope.EXPENSE, "icon", "#777777", true, false,
                DomainFixtures.NOW, DomainFixtures.NOW);
    }

    private static Tag tag(String name, int ignoredOrder) {
        return new Tag(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name,
                "#65846A", true, DomainFixtures.NOW, DomainFixtures.NOW);
    }

    private static Settings settingsWithDefaults(UUID incomeDefaultId, UUID expenseDefaultId) {
        Settings defaults = DomainFixtures.settings();
        return new Settings(defaults.lastViewMode(), defaults.lastSelectedDate(),
                defaults.lastCalendarMetric(), defaults.lastCategoryId(), defaults.lastTagIds(),
                incomeDefaultId, expenseDefaultId);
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

    private static JList<?> list(Container container) {
        List<JList> lists = new ArrayList<>();
        collect(container, JList.class, lists);
        if (lists.isEmpty()) {
            throw new AssertionError("JList not found");
        }
        return lists.get(0);
    }

    private static JList<?> categoryList(Container container) {
        List<JList> lists = new ArrayList<>();
        collect(container, JList.class, lists);
        for (JList list : lists) {
            if (list.getModel().getSize() > 0
                    && "Category".equals(list.getModel().getElementAt(0).getClass().getSimpleName())) {
                return list;
            }
        }
        throw new AssertionError("Category JList not found");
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

    private static final class FixedUsageService implements MetadataUsageService {
        private final UUID incomeDefaultId;
        private final UUID expenseDefaultId;

        private FixedUsageService(UUID expenseDefaultId, UUID incomeDefaultId) {
            this.expenseDefaultId = expenseDefaultId;
            this.incomeDefaultId = incomeDefaultId;
        }

        @Override
        public CategoryUsage categoryUsage(UUID categoryId) {
            return new CategoryUsage(categoryId, "分类" + categoryId,
                    categoryId.equals(incomeDefaultId), categoryId.equals(expenseDefaultId),
                    List.of());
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
            return new DisabledReferenceReport(List.of(), Set.of(), Set.of());
        }
    }

    private static final class BlockingMetadataService implements MetadataService {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        @Override
        public Result<CommandSuccess<Category>> createCategory(CreateCategoryCommand command) {
            started.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release metadata write");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("metadata write interrupted", exception);
            }
            return Result.Failure.of(ErrorCode.STORAGE_WRITE_FAILED, "test write failure");
        }

        @Override
        public Result<CommandSuccess<Category>> updateCategory(UpdateCategoryCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Category>> setCategoryEnabled(
                SetCategoryEnabledCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Void>> deleteCategory(DeleteCategoryCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> createTag(CreateTagCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> updateTag(UpdateTagCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> setTagEnabled(SetTagEnabledCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Void>> deleteTag(DeleteTagCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Settings>> setDefaultCategories(
                SetDefaultCategoriesCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }
    }

    private static final class RecordingMetadataService implements MetadataService {
        private int createCategoryCalls;
        private int createTagCalls;

        @Override
        public Result<CommandSuccess<Category>> createCategory(CreateCategoryCommand command) {
            createCategoryCalls++;
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Category>> updateCategory(UpdateCategoryCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Category>> setCategoryEnabled(
                SetCategoryEnabledCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Void>> deleteCategory(DeleteCategoryCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> createTag(CreateTagCommand command) {
            createTagCalls++;
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> updateTag(UpdateTagCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Tag>> setTagEnabled(SetTagEnabledCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Void>> deleteTag(DeleteTagCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
        }

        @Override
        public Result<CommandSuccess<Settings>> setDefaultCategories(
                SetDefaultCategoriesCommand command) {
            return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "not used");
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
