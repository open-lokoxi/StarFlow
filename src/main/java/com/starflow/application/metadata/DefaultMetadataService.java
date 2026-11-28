package com.starflow.application.metadata;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.CommitSuccess;
import com.starflow.application.commit.CommandRejectedException;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;

/** Default DEV-07 category, tag, and default-category use cases. */
public final class DefaultMetadataService implements MetadataService {
    private final CommitCoordinator coordinator;
    private final Clock clock;

    public DefaultMetadataService(CommitCoordinator coordinator, Clock clock) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Result<CommandSuccess<Category>> createCategory(CreateCategoryCommand command) {
        Objects.requireNonNull(command, "command");
        UUID categoryId = UUID.randomUUID();
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireUniqueCategoryName(snapshot, command.name(), null);
            LocalDateTime now = now();
            Category category = new Category(categoryId, command.name(), command.scope(),
                    command.iconKey(), command.colorHex(), command.enabled(), false, now, now);
            return withCategories(snapshot.data(), append(snapshot.data().categories(), category));
        });
        return mapCommit(commit, snapshot -> findCategory(snapshot, categoryId));
    }

    @Override
    public Result<CommandSuccess<Category>> updateCategory(UpdateCategoryCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Category existing = requireCategory(snapshot, command.categoryId());
            requireUniqueCategoryName(snapshot, command.name(), command.categoryId());
            validateCategoryScopeChange(snapshot, existing, command.scope());
            Category updated = new Category(existing.id(), command.name(), command.scope(),
                    command.iconKey(), command.colorHex(), existing.enabled(), existing.builtIn(),
                    existing.createdAt(), nowNotBefore(existing.createdAt()));
            return withCategories(snapshot.data(), replaceCategory(snapshot.data().categories(), updated));
        });
        return mapCommit(commit, snapshot -> findCategory(snapshot, command.categoryId()));
    }

    @Override
    public Result<CommandSuccess<Category>> setCategoryEnabled(SetCategoryEnabledCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Category existing = requireCategory(snapshot, command.categoryId());
            if (!command.enabled() && isDefaultCategory(snapshot.data().settings(), existing.id())) {
                throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "categoryId",
                        "默认分类不能停用，请先切换默认分类。");
            }
            Category updated = new Category(existing.id(), existing.name(), existing.scope(),
                    existing.iconKey(), existing.colorHex(), command.enabled(), existing.builtIn(),
                    existing.createdAt(), nowNotBefore(existing.createdAt()));
            return withCategories(snapshot.data(), replaceCategory(snapshot.data().categories(), updated));
        });
        return mapCommit(commit, snapshot -> findCategory(snapshot, command.categoryId()));
    }

    @Override
    public Result<CommandSuccess<Void>> deleteCategory(DeleteCategoryCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Category existing = requireCategory(snapshot, command.categoryId());
            Settings settings = snapshot.data().settings();
            if (isDefaultCategory(settings, existing.id())) {
                throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "categoryId",
                        "默认分类不能删除，请先切换默认分类。");
            }

            List<Bill> referencing = snapshot.data().bills().stream()
                    .filter(bill -> bill.categoryId().equals(existing.id()))
                    .toList();
            UUID incomeReplacement = null;
            UUID expenseReplacement = null;
            if (referencing.stream().anyMatch(bill -> bill.type() == BillType.INCOME)) {
                incomeReplacement = command.incomeReplacementCategoryId() == null
                        ? settings.defaultIncomeCategoryId() : command.incomeReplacementCategoryId();
                requireReplacement(snapshot, incomeReplacement, BillType.INCOME, existing.id());
            }
            if (referencing.stream().anyMatch(bill -> bill.type() == BillType.EXPENSE)) {
                expenseReplacement = command.expenseReplacementCategoryId() == null
                        ? settings.defaultExpenseCategoryId() : command.expenseReplacementCategoryId();
                requireReplacement(snapshot, expenseReplacement, BillType.EXPENSE, existing.id());
            }

            UUID finalIncomeReplacement = incomeReplacement;
            UUID finalExpenseReplacement = expenseReplacement;
            List<Bill> bills = snapshot.data().bills().stream()
                    .map(bill -> {
                        if (!bill.categoryId().equals(existing.id())) {
                            return bill;
                        }
                        UUID replacement = bill.type() == BillType.INCOME
                                ? finalIncomeReplacement : finalExpenseReplacement;
                        return new Bill(bill.id(), bill.submissionId(), bill.amountCent(), bill.type(),
                                bill.occurredAt(), bill.timePrecision(), bill.merchantOrPurpose(),
                                replacement, bill.tagIds(), bill.paymentMethod(), bill.note(), bill.source(),
                                bill.importBatchId(), bill.dedupKey(), bill.createdAt(),
                                nowNotBefore(bill.createdAt()));
                    })
                    .toList();
            List<Category> categories = snapshot.data().categories().stream()
                    .filter(category -> !category.id().equals(existing.id()))
                    .toList();
            Settings updatedSettings = settings.lastCategoryId() == null
                    || !settings.lastCategoryId().equals(existing.id())
                    ? settings : withLastCategory(settings, null);
            return new AppData(snapshot.data().schemaVersion(), snapshot.data().savedAt(), bills,
                    categories, snapshot.data().tags(), snapshot.data().importBatches(), updatedSettings);
        });
        return mapVoidCommit(commit);
    }

    @Override
    public Result<CommandSuccess<Tag>> createTag(CreateTagCommand command) {
        Objects.requireNonNull(command, "command");
        UUID tagId = UUID.randomUUID();
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireUniqueTagName(snapshot, command.name(), null);
            LocalDateTime now = now();
            Tag tag = new Tag(tagId, command.name(), command.colorHex(), command.enabled(), now, now);
            return withTags(snapshot.data(), append(snapshot.data().tags(), tag));
        });
        return mapCommit(commit, snapshot -> findTag(snapshot, tagId));
    }

    @Override
    public Result<CommandSuccess<Tag>> updateTag(UpdateTagCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Tag existing = requireTag(snapshot, command.tagId());
            requireUniqueTagName(snapshot, command.name(), command.tagId());
            Tag updated = new Tag(existing.id(), command.name(), command.colorHex(), existing.enabled(),
                    existing.createdAt(), nowNotBefore(existing.createdAt()));
            return withTags(snapshot.data(), replaceTag(snapshot.data().tags(), updated));
        });
        return mapCommit(commit, snapshot -> findTag(snapshot, command.tagId()));
    }

    @Override
    public Result<CommandSuccess<Tag>> setTagEnabled(SetTagEnabledCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Tag existing = requireTag(snapshot, command.tagId());
            Tag updated = new Tag(existing.id(), existing.name(), existing.colorHex(), command.enabled(),
                    existing.createdAt(), nowNotBefore(existing.createdAt()));
            return withTags(snapshot.data(), replaceTag(snapshot.data().tags(), updated));
        });
        return mapCommit(commit, snapshot -> findTag(snapshot, command.tagId()));
    }

    @Override
    public Result<CommandSuccess<Void>> deleteTag(DeleteTagCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Tag existing = requireTag(snapshot, command.tagId());
            List<Bill> bills = snapshot.data().bills().stream()
                    .map(bill -> {
                        if (!bill.tagIds().contains(existing.id())) {
                            return bill;
                        }
                        List<UUID> nextTags = bill.tagIds().stream()
                                .filter(tagId -> !tagId.equals(existing.id()))
                                .toList();
                        return new Bill(bill.id(), bill.submissionId(), bill.amountCent(), bill.type(),
                                bill.occurredAt(), bill.timePrecision(), bill.merchantOrPurpose(),
                                bill.categoryId(), nextTags, bill.paymentMethod(), bill.note(), bill.source(),
                                bill.importBatchId(), bill.dedupKey(), bill.createdAt(),
                                nowNotBefore(bill.createdAt()));
                    })
                    .toList();
            List<Tag> tags = snapshot.data().tags().stream()
                    .filter(tag -> !tag.id().equals(existing.id()))
                    .toList();
            Settings settings = snapshot.data().settings();
            List<UUID> lastTagIds = settings.lastTagIds().stream()
                    .filter(tagId -> !tagId.equals(existing.id()))
                    .toList();
            Settings updatedSettings = new Settings(settings.lastViewMode(), settings.lastSelectedDate(),
                    settings.lastCalendarMetric(), settings.lastCategoryId(), lastTagIds,
                    settings.defaultIncomeCategoryId(), settings.defaultExpenseCategoryId());
            return new AppData(snapshot.data().schemaVersion(), snapshot.data().savedAt(), bills,
                    snapshot.data().categories(), tags, snapshot.data().importBatches(), updatedSettings);
        });
        return mapVoidCommit(commit);
    }

    @Override
    public Result<CommandSuccess<Settings>> setDefaultCategories(SetDefaultCategoriesCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            requireReplacement(snapshot, command.defaultIncomeCategoryId(), BillType.INCOME, null);
            requireReplacement(snapshot, command.defaultExpenseCategoryId(), BillType.EXPENSE, null);
            Settings existing = snapshot.data().settings();
            Settings updated = new Settings(existing.lastViewMode(), existing.lastSelectedDate(),
                    existing.lastCalendarMetric(), existing.lastCategoryId(), existing.lastTagIds(),
                    command.defaultIncomeCategoryId(), command.defaultExpenseCategoryId());
            return withSettings(snapshot.data(), updated);
        });
        return mapCommit(commit, snapshot -> snapshot.data().settings());
    }

    private void validateCategoryScopeChange(AppSnapshot snapshot, Category existing,
                                             com.starflow.domain.enums.CategoryScope scope) {
        Settings settings = snapshot.data().settings();
        if (existing.id().equals(settings.defaultIncomeCategoryId()) && !scope.supports(BillType.INCOME)) {
            throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "scope",
                    "该分类是收入默认分类，不能改为不兼容收入的范围。");
        }
        if (existing.id().equals(settings.defaultExpenseCategoryId())
                && !scope.supports(BillType.EXPENSE)) {
            throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "scope",
                    "该分类是支出默认分类，不能改为不兼容支出的范围。");
        }
        for (Bill bill : snapshot.data().bills()) {
            if (bill.categoryId().equals(existing.id()) && !scope.supports(bill.type())) {
                throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "scope",
                        "修改后的分类范围与已有账单不兼容。");
            }
        }
    }

    private static void requireReplacement(AppSnapshot snapshot, UUID categoryId, BillType type,
                                           UUID deletedCategoryId) {
        Category category = snapshot.categoriesById().get(categoryId);
        if (category == null) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "replacementCategoryId",
                    "替代分类不存在。");
        }
        if (deletedCategoryId != null && category.id().equals(deletedCategoryId)) {
            throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "replacementCategoryId",
                    "替代分类不能是被删除的分类。");
        }
        if (!category.enabled() || !category.scope().supports(type)) {
            throw CommandRejectedException.field(ErrorCode.REFERENCE_CONFLICT, "replacementCategoryId",
                    "替代分类必须启用且与账单类型兼容。");
        }
    }

    private static void requireRevision(AppSnapshot snapshot, long baseRevision) {
        if (snapshot.revision() != baseRevision) {
            throw CommandRejectedException.of(ErrorCode.STALE_SNAPSHOT,
                    "账本已发生变化，请刷新后重新确认。");
        }
    }

    private static Category requireCategory(AppSnapshot snapshot, UUID categoryId) {
        Category category = snapshot.categoriesById().get(categoryId);
        if (category == null) {
            throw CommandRejectedException.field(ErrorCode.NOT_FOUND, "categoryId",
                    "分类已不存在，请刷新后重试。");
        }
        return category;
    }

    private static Tag requireTag(AppSnapshot snapshot, UUID tagId) {
        Tag tag = snapshot.tagsById().get(tagId);
        if (tag == null) {
            throw CommandRejectedException.field(ErrorCode.NOT_FOUND, "tagId",
                    "标签已不存在，请刷新后重试。");
        }
        return tag;
    }

    private static void requireUniqueCategoryName(AppSnapshot snapshot, String name, UUID exceptId) {
        String key = name.strip().toLowerCase(Locale.ROOT);
        boolean duplicate = snapshot.data().categories().stream()
                .anyMatch(category -> !category.id().equals(exceptId)
                        && category.name().toLowerCase(Locale.ROOT).equals(key));
        if (duplicate) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "name",
                    "分类名称已存在。");
        }
    }

    private static void requireUniqueTagName(AppSnapshot snapshot, String name, UUID exceptId) {
        String key = name.strip().toLowerCase(Locale.ROOT);
        boolean duplicate = snapshot.data().tags().stream()
                .anyMatch(tag -> !tag.id().equals(exceptId)
                        && tag.name().toLowerCase(Locale.ROOT).equals(key));
        if (duplicate) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "name",
                    "标签名称已存在。");
        }
    }

    private static boolean isDefaultCategory(Settings settings, UUID categoryId) {
        return categoryId.equals(settings.defaultIncomeCategoryId())
                || categoryId.equals(settings.defaultExpenseCategoryId());
    }

    private static Category findCategory(AppSnapshot snapshot, UUID categoryId) {
        return snapshot.categoriesById().get(categoryId);
    }

    private static Tag findTag(AppSnapshot snapshot, UUID tagId) {
        return snapshot.tagsById().get(tagId);
    }

    private static <T> Result<CommandSuccess<T>> mapCommit(Result<CommitSuccess> result,
                                                           Function<AppSnapshot, T> value) {
        if (result instanceof Result.Success<CommitSuccess> success) {
            CommitSuccess commit = success.value();
            return new Result.Success<>(CommandSuccess.committed(value.apply(commit.snapshot()),
                    commit.newRevision(), commit.notificationFailures()));
        }
        return copyFailure((Result.Failure<CommitSuccess>) result);
    }

    private static Result<CommandSuccess<Void>> mapVoidCommit(Result<CommitSuccess> result) {
        if (result instanceof Result.Success<CommitSuccess> success) {
            CommitSuccess commit = success.value();
            return new Result.Success<>(CommandSuccess.committed(null, commit.newRevision(),
                    commit.notificationFailures()));
        }
        return copyFailure((Result.Failure<CommitSuccess>) result);
    }

    private static <T> Result.Failure<CommandSuccess<T>> copyFailure(Result.Failure<CommitSuccess> failure) {
        return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                failure.sourceRow(), failure.path(), failure.technicalCause());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private LocalDateTime nowNotBefore(LocalDateTime createdAt) {
        LocalDateTime now = now();
        return now.isBefore(createdAt) ? createdAt : now;
    }

    private static <T> List<T> append(List<T> values, T value) {
        List<T> copy = new ArrayList<>(values);
        copy.add(value);
        return List.copyOf(copy);
    }

    private static List<Category> replaceCategory(List<Category> values, Category replacement) {
        List<Category> copy = new ArrayList<>(values);
        for (int index = 0; index < copy.size(); index++) {
            if (copy.get(index).id().equals(replacement.id())) {
                copy.set(index, replacement);
                return List.copyOf(copy);
            }
        }
        throw new IllegalStateException("category disappeared during candidate construction");
    }

    private static List<Tag> replaceTag(List<Tag> values, Tag replacement) {
        List<Tag> copy = new ArrayList<>(values);
        for (int index = 0; index < copy.size(); index++) {
            if (copy.get(index).id().equals(replacement.id())) {
                copy.set(index, replacement);
                return List.copyOf(copy);
            }
        }
        throw new IllegalStateException("tag disappeared during candidate construction");
    }

    private static Settings withLastCategory(Settings settings, UUID lastCategoryId) {
        return new Settings(settings.lastViewMode(), settings.lastSelectedDate(),
                settings.lastCalendarMetric(), lastCategoryId, settings.lastTagIds(),
                settings.defaultIncomeCategoryId(), settings.defaultExpenseCategoryId());
    }

    private static AppData withCategories(AppData data, List<Category> categories) {
        return new AppData(data.schemaVersion(), data.savedAt(), data.bills(), categories,
                data.tags(), data.importBatches(), data.settings());
    }

    private static AppData withTags(AppData data, List<Tag> tags) {
        return new AppData(data.schemaVersion(), data.savedAt(), data.bills(), data.categories(),
                tags, data.importBatches(), data.settings());
    }

    private static AppData withSettings(AppData data, Settings settings) {
        return new AppData(data.schemaVersion(), data.savedAt(), data.bills(), data.categories(),
                data.tags(), data.importBatches(), settings);
    }
}
