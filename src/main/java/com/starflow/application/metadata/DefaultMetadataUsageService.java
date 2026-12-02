package com.starflow.application.metadata;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.application.commit.SnapshotStore;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;

/** Read-only reference summaries backed by the current committed snapshot. */
public final class DefaultMetadataUsageService implements MetadataUsageService {
    private static final Comparator<Bill> BILL_ORDER = Comparator
            .comparing(Bill::occurredAt, Comparator.reverseOrder())
            .thenComparing(Bill::createdAt, Comparator.reverseOrder())
            .thenComparing(Bill::id);

    private final SnapshotStore snapshotStore;

    public DefaultMetadataUsageService(SnapshotStore snapshotStore) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
    }

    @Override
    public CategoryUsage categoryUsage(UUID categoryId) {
        Objects.requireNonNull(categoryId, "categoryId");
        AppSnapshot snapshot = snapshotStore.current();
        Category category = snapshot.categoriesById().get(categoryId);
        if (category == null) {
            throw new IllegalArgumentException("分类不存在。");
        }
        List<ReferenceBillView> bills = bills(snapshot).stream()
                .filter(bill -> bill.categoryId().equals(categoryId))
                .map(bill -> reference(snapshot, bill))
                .toList();
        return new CategoryUsage(category.id(), category.name(),
                category.id().equals(snapshot.data().settings().defaultIncomeCategoryId()),
                category.id().equals(snapshot.data().settings().defaultExpenseCategoryId()), bills);
    }

    @Override
    public TagUsage tagUsage(UUID tagId) {
        Objects.requireNonNull(tagId, "tagId");
        AppSnapshot snapshot = snapshotStore.current();
        Tag tag = snapshot.tagsById().get(tagId);
        if (tag == null) {
            throw new IllegalArgumentException("标签不存在。");
        }
        List<ReferenceBillView> bills = bills(snapshot).stream()
                .filter(bill -> bill.tagIds().contains(tagId))
                .map(bill -> reference(snapshot, bill))
                .toList();
        return new TagUsage(tag.id(), tag.name(), bills);
    }

    @Override
    public DisabledReferenceReport disabledReferenceReport() {
        AppSnapshot snapshot = snapshotStore.current();
        List<ReferenceBillView> affected = new ArrayList<>();
        Set<UUID> disabledCategories = new LinkedHashSet<>();
        Set<UUID> disabledTags = new LinkedHashSet<>();

        for (Bill bill : bills(snapshot)) {
            Category category = snapshot.categoriesById().get(bill.categoryId());
            boolean categoryDisabled = category != null && !category.enabled();
            List<UUID> billDisabledTags = bill.tagIds().stream()
                    .filter(tagId -> {
                        Tag tag = snapshot.tagsById().get(tagId);
                        return tag != null && !tag.enabled();
                    })
                    .toList();
            if (categoryDisabled || !billDisabledTags.isEmpty()) {
                affected.add(reference(snapshot, bill));
                if (categoryDisabled) {
                    disabledCategories.add(category.id());
                }
                disabledTags.addAll(billDisabledTags);
            }
        }
        return new DisabledReferenceReport(affected, disabledCategories, disabledTags);
    }

    @Override
    public java.util.Map<UUID, Integer> allCategoryUsageCounts() {
        java.util.Map<UUID, Integer> counts = new java.util.HashMap<>();
        for (Bill bill : snapshotStore.current().data().bills()) {
            counts.merge(bill.categoryId(), 1, Integer::sum);
        }
        return java.util.Map.copyOf(counts);
    }

    @Override
    public java.util.Map<UUID, Integer> allTagUsageCounts() {
        java.util.Map<UUID, Integer> counts = new java.util.HashMap<>();
        for (Bill bill : snapshotStore.current().data().bills()) {
            for (UUID tagId : bill.tagIds()) {
                counts.merge(tagId, 1, Integer::sum);
            }
        }
        return java.util.Map.copyOf(counts);
    }
    private static List<Bill> bills(AppSnapshot snapshot) {
        return snapshot.data().bills().stream().sorted(BILL_ORDER).toList();
    }

    private static ReferenceBillView reference(AppSnapshot snapshot, Bill bill) {
        Category category = snapshot.categoriesById().get(bill.categoryId());
        List<UUID> tagIds = bill.tagIds();
        List<String> tagNames = tagIds.stream()
                .map(snapshot.tagsById()::get)
                .map(tag -> tag == null ? "" : tag.name())
                .toList();
        return new ReferenceBillView(bill.id(), bill.occurredAt(), bill.type(), bill.amountCent(),
                bill.merchantOrPurpose(), bill.categoryId(),
                category == null ? "" : category.name(), tagIds, tagNames);
    }
}
