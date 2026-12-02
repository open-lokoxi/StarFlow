package com.starflow.application.query;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.model.Tag;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.ordering.DisplayNameOrder;

/** QueryService 的正式实现；筛选、关键词和排序均只在此处定义。 */
public final class DefaultQueryService implements QueryService {
    @Override
    public List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range,
                                BillSortKey sortKey) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(sortKey, "sortKey");
        String keyword = query.keyword().toLowerCase(Locale.ROOT);
        List<MatchedBill> matched = new ArrayList<>();
        for (Bill bill : snapshot.data().bills()) {
            if (range != null && !range.contains(bill.occurredAt().toLocalDate())) {
                continue;
            }
            if (!query.types().isEmpty() && !query.types().contains(bill.type())) {
                continue;
            }
            if (!query.categoryIds().isEmpty() && !query.categoryIds().contains(bill.categoryId())) {
                continue;
            }
            if (!query.tagIds().isEmpty() && bill.tagIds().stream().noneMatch(query.tagIds()::contains)) {
                continue;
            }
            if (query.importBatchId() != null && !query.importBatchId().equals(bill.importBatchId())) {
                continue;
            }
            Category category = snapshot.categoriesById().get(bill.categoryId());
            if (category == null) {
                throw new IllegalStateException("快照缺少账单分类：" + bill.categoryId());
            }
            List<Tag> tags = resolveTags(snapshot, bill);
            if (!keyword.isEmpty() && !matchesKeyword(bill, category, tags, keyword)) {
                continue;
            }
            matched.add(new MatchedBill(bill, category, tags));
        }
        matched.sort(comparator(sortKey));
        return matched.stream().map(DefaultQueryService::toView).toList();
    }

    @Override
    public List<ImportBatchSummaryView> listImportBatches(AppSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        Map<UUID, LocalDate> latestByBatch = new HashMap<>();
        for (Bill bill : snapshot.data().bills()) {
            if (bill.importBatchId() != null) {
                LocalDate date = bill.occurredAt().toLocalDate();
                latestByBatch.merge(bill.importBatchId(), date,
                        (left, right) -> left.isAfter(right) ? left : right);
            }
        }
        return snapshot.data().importBatches().stream()
                .sorted(Comparator.comparing(ImportBatch::importedAt).reversed()
                        .thenComparing(ImportBatch::id))
                .map(batch -> new ImportBatchSummaryView(batch.id(), batch.fileName(),
                        batch.platform(), batch.importedAt(), batch.acceptedRows(),
                        latestByBatch.get(batch.id())))
                .toList();
    }

    private static Comparator<MatchedBill> comparator(BillSortKey sortKey) {
        Comparator<MatchedBill> id = Comparator.comparing(m -> m.bill().id());
        return switch (sortKey) {
            case OCCURRED_DESC -> Comparator.comparing((MatchedBill m) -> m.bill().occurredAt()).reversed()
                    .thenComparing(m -> m.bill().createdAt(), Comparator.reverseOrder()).thenComparing(id);
            case OCCURRED_ASC -> Comparator.comparing((MatchedBill m) -> m.bill().occurredAt())
                    .thenComparing(m -> m.bill().createdAt()).thenComparing(id);
            case CREATED_DESC -> Comparator.comparing((MatchedBill m) -> m.bill().createdAt()).reversed()
                    .thenComparing(m -> m.bill().occurredAt(), Comparator.reverseOrder()).thenComparing(id);
            case AMOUNT_DESC -> Comparator.comparingLong((MatchedBill m) -> m.bill().amountCent()).reversed()
                    .thenComparing(m -> m.bill().occurredAt(), Comparator.reverseOrder()).thenComparing(id);
            case AMOUNT_ASC -> Comparator.comparingLong((MatchedBill m) -> m.bill().amountCent())
                    .thenComparing(m -> m.bill().occurredAt(), Comparator.reverseOrder()).thenComparing(id);
        };
    }

    private static List<Tag> resolveTags(AppSnapshot snapshot, Bill bill) {
        List<Tag> tags = new ArrayList<>();
        for (UUID id : bill.tagIds()) {
            Tag tag = snapshot.tagsById().get(id);
            if (tag == null) {
                throw new IllegalStateException("快照缺少账单标签：" + id);
            }
            tags.add(tag);
        }
        tags.sort(DisplayNameOrder.comparator(Tag::name, Tag::id));
        return List.copyOf(tags);
    }

    private static boolean matchesKeyword(Bill bill, Category category, List<Tag> tags, String keyword) {
        return contains(bill.merchantOrPurpose(), keyword) || contains(bill.note(), keyword)
                || contains(category.name(), keyword)
                || tags.stream().anyMatch(tag -> contains(tag.name(), keyword));
    }

    private static boolean contains(String text, String keyword) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private static BillView toView(MatchedBill matched) {
        Bill bill = matched.bill();
        List<UUID> tagIds = matched.tags().stream().map(Tag::id).toList();
        List<String> tagNames = matched.tags().stream().map(Tag::name).toList();
        return new BillView(bill.id(), bill.occurredAt(), bill.timePrecision(), bill.createdAt(),
                bill.type(), bill.amountCent(), bill.merchantOrPurpose(), bill.categoryId(),
                matched.category().name(), matched.category().iconKey(),
                matched.category().colorHex(), matched.category().enabled(), tagIds, tagNames,
                bill.paymentMethod(), bill.note(), bill.source(), bill.importBatchId());
    }

    private record MatchedBill(Bill bill, Category category, List<Tag> tags) {
    }
}
