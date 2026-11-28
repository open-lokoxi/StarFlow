package com.starflow.domain.model;

import java.time.Clock;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.starflow.domain.DomainValidationException;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public final class AppSnapshot {
    private final long revision;
    private final AppData data;
    private final Map<UUID, Category> categoriesById;
    private final Map<UUID, Tag> tagsById;
    private final Map<UUID, ImportBatch> importBatchesById;

    public AppSnapshot(long revision, AppData data) {
        this(revision, data, Clock.systemDefaultZone());
    }

    public AppSnapshot(long revision, AppData data, Clock clock) {
        if (revision < 0) {
            throw new IllegalArgumentException("revision 不能为负数。");
        }
        this.revision = revision;
        this.data = requireNonNull(data, "data");
        requireNonNull(clock, "clock");
        this.categoriesById = indexById(data.categories(), "categories");
        this.tagsById = indexById(data.tags(), "tags");
        this.importBatchesById = indexById(data.importBatches(), "importBatches");
        validateUniqueAllIds();
        validateBills(clock);
        validateDefaultCategories();

    }

    public long revision() {
        return revision;
    }

    public AppData data() {
        return data;
    }

    public Map<UUID, Category> categoriesById() {
        return Collections.unmodifiableMap(categoriesById);
    }

    public Map<UUID, Tag> tagsById() {
        return Collections.unmodifiableMap(tagsById);
    }

    public Map<UUID, ImportBatch> importBatchesById() {
        return Collections.unmodifiableMap(importBatchesById);
    }

    private void validateBills(Clock clock) {
        for (Bill bill : data.bills()) {
            Bill.requireNotFuture(bill.occurredAt().toLocalDate(), clock);
            Category category = categoriesById.get(bill.categoryId());
            if (category == null) {
                fail("categoryId", "账单引用了不存在的分类：" + bill.id());
            }
            if (!category.scope().supports(bill.type())) {
                fail("categoryId", "账单 " + bill.id() + " 的分类与收支类型不兼容。");
            }
            if (bill.importBatchId() != null) {
                ImportBatch batch = importBatchesById.get(bill.importBatchId());
                if (batch == null) {
                    fail("importBatchId", "账单 " + bill.id() + " 引用了不存在的导入批次。");
                }
                if (batch.platform() != bill.source()) {
                    fail("importBatchId", "账单 " + bill.id() + " 的来源与导入批次平台不一致。");
                }
            }
            for (UUID tagId : bill.tagIds()) {
                if (!tagsById.containsKey(tagId)) {
                    fail("tagIds", "账单 " + bill.id() + " 引用了不存在的标签：" + tagId);
                }
            }
        }
    }

    private void validateUniqueAllIds() {
        Set<UUID> all = new HashSet<>();
        collectIds(data.bills().stream().map(Bill::id).toList(), "bills", all);
        collectUnique(data.bills().stream().map(Bill::submissionId).toList(), "bills.submissionId");
        collectIds(data.categories().stream().map(Category::id).toList(), "categories", all);
        collectIds(data.tags().stream().map(Tag::id).toList(), "tags", all);
        collectIds(data.importBatches().stream().map(ImportBatch::id).toList(), "importBatches", all);
    }

    private static <T> Map<UUID, T> indexById(List<T> values, String field) {
        Map<UUID, UUID> seen = new LinkedHashMap<>();
        Map<UUID, T> result = new LinkedHashMap<>();
        for (T value : values) {
            UUID id = switch (value) {
                case Category category -> category.id();
                case Tag tag -> tag.id();
                case ImportBatch batch -> batch.id();
                default -> throw new IllegalStateException("不支持的索引类型。");
            };
            if (seen.put(id, id) != null) {
                throw new DomainValidationException(field, field + " 中存在重复 ID：" + id);
            }
            result.put(id, value);
        }
        return result;
    }

    private static void collectIds(List<UUID> ids, String field, Set<UUID> all) {
        for (UUID id : ids) {
            if (!all.add(id)) {
                throw new DomainValidationException(field, "多个实体复用了相同 ID：" + id);
            }
        }
    }

    private static void collectUnique(List<UUID> ids, String field) {
        Set<UUID> seen = new HashSet<>();
        for (UUID id : ids) {
            if (!seen.add(id)) {
                throw new DomainValidationException(field, field + " duplicate ID: " + id);
            }
        }
    }

    private void validateDefaultCategories() {
        Settings settings = data.settings();
        Category income = categoriesById.get(settings.defaultIncomeCategoryId());
        if (income == null || !income.enabled()
                || !income.scope().supports(com.starflow.domain.enums.BillType.INCOME)) {
            fail("settings.defaultIncomeCategoryId", "default income category is invalid");
        }
        Category expense = categoriesById.get(settings.defaultExpenseCategoryId());
        if (expense == null || !expense.enabled()
                || !expense.scope().supports(com.starflow.domain.enums.BillType.EXPENSE)) {
            fail("settings.defaultExpenseCategoryId", "default expense category is invalid");
        }
    }

    /**
     * 返回清理失效偏好后的数据；调用方需把返回值作为新的候选快照保存。
     */
    public AppData cleanedPreferences() {
        Settings settings = data.settings();
        boolean categoryInvalid = settings.lastCategoryId() != null
                && !categoriesById.containsKey(settings.lastCategoryId());
        boolean tagsInvalid = settings.lastTagIds().stream().anyMatch(id -> !tagsById.containsKey(id));
        if (categoryInvalid || tagsInvalid) {
            UUID categoryId = categoryInvalid ? null : settings.lastCategoryId();
            List<UUID> tagIds = settings.lastTagIds().stream()
                    .filter(tagsById::containsKey)
                    .toList();
            // Persistence stores cleaned preferences with the next business save.
            return new AppData(data.schemaVersion(), data.savedAt(), data.bills(), data.categories(),
                    data.tags(), data.importBatches(),
                    new Settings(settings.lastViewMode(), settings.lastSelectedDate(),
                            settings.lastCalendarMetric(), categoryId, tagIds,
                            settings.defaultIncomeCategoryId(), settings.defaultExpenseCategoryId()));
        }
        return data;
    }

    private static void fail(String field, String message) {
        throw new DomainValidationException(field, message);
    }
}
