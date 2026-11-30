package com.starflow.application.query;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.domain.statistics.DateRange;

/**
 * 一次性线性扫描快照完成筛选与排序，不缓存、不改写快照。
 * 首版数据量小，保持单一口径比提前优化更重要。
 */
public final class DefaultQueryService implements QueryService {

    /**
     * 列表排序：发生时间降序，其次创建时间降序，最后按 ID 字符串升序保证稳定。
     */
    private static final Comparator<Bill> LIST_ORDER =
            Comparator.comparing(Bill::occurredAt, Comparator.reverseOrder())
                    .thenComparing(Bill::createdAt, Comparator.reverseOrder())
                    .thenComparing(bill -> bill.id().toString());

    /**
     * 标签展示顺序与 DEV-07 一致：中文名称、名称相同时按 UUID，不再使用 sortOrder。
     */
    private static final Comparator<Tag> TAG_ORDER =
            DisplayNameOrder.comparator(Tag::name, Tag::id);

    @Override
    public List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range,
                                BillType temporaryType) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(query, "query");
        Map<UUID, Category> categories = snapshot.categoriesById();
        Map<UUID, Tag> tags = snapshot.tagsById();
        String keyword = normalizeForMatch(query.keyword());

        List<Bill> matched = new ArrayList<>();
        Map<UUID, List<Tag>> tagsByBill = new HashMap<>();
        for (Bill bill : snapshot.data().bills()) {
            if (!matchesScope(bill, query, range, temporaryType)) {
                continue;
            }
            Category category = categories.get(bill.categoryId());
            if (category == null) {
                throw new IllegalStateException("快照缺少账单引用的分类：" + bill.categoryId());
            }
            List<Tag> billTags = resolveTags(bill, tags);
            if (!matchesKeyword(bill, category, billTags, keyword)) {
                continue;
            }
            matched.add(bill);
            tagsByBill.put(bill.id(), billTags);
        }
        matched.sort(LIST_ORDER);
        List<BillView> views = new ArrayList<>(matched.size());
        for (Bill bill : matched) {
            views.add(toView(bill, categories.get(bill.categoryId()), tagsByBill.get(bill.id())));
        }
        return List.copyOf(views);
    }

    private static boolean matchesScope(Bill bill, BillQuery query, DateRange range,
                                        BillType temporaryType) {
        if (query.type() != null && bill.type() != query.type()) {
            return false;
        }
        if (temporaryType != null && bill.type() != temporaryType) {
            return false;
        }
        if (range != null && !range.contains(bill.occurredAt().toLocalDate())) {
            return false;
        }
        if (query.categoryId() != null && !query.categoryId().equals(bill.categoryId())) {
            return false;
        }
        if (!matchesAnyTag(bill, query.tagIds())) {
            return false;
        }
        return query.importBatchId() == null || query.importBatchId().equals(bill.importBatchId());
    }

    /**
     * 多标签为 OR：账单只要含有任一选中标签即命中。
     */
    private static boolean matchesAnyTag(Bill bill, List<UUID> tagIds) {
        if (tagIds.isEmpty()) {
            return true;
        }
        for (UUID tagId : tagIds) {
            if (bill.tagIds().contains(tagId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 关键词匹配用途、备注、分类名和标签名；传入的 keyword 已小写并去除首尾空白。
     */
    private static boolean matchesKeyword(Bill bill, Category category, List<Tag> billTags,
                                          String keyword) {
        if (keyword == null) {
            return true;
        }
        if (containsIgnoreCase(bill.merchantOrPurpose(), keyword)
                || containsIgnoreCase(bill.note(), keyword)
                || containsIgnoreCase(category.name(), keyword)) {
            return true;
        }
        for (Tag tag : billTags) {
            if (containsIgnoreCase(tag.name(), keyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(String value, String lowerCaseKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerCaseKeyword);
    }

    /**
     * 标签按中文名称、ID 稳定排序，页面展示与筛选后的顺序保持一致。
     */
    private static List<Tag> resolveTags(Bill bill, Map<UUID, Tag> tags) {
        List<Tag> resolved = new ArrayList<>(bill.tagIds().size());
        for (UUID tagId : bill.tagIds()) {
            Tag tag = tags.get(tagId);
            if (tag == null) {
                throw new IllegalStateException("快照缺少账单引用的标签：" + tagId);
            }
            resolved.add(tag);
        }
        resolved.sort(TAG_ORDER);
        return resolved;
    }

    private static BillView toView(Bill bill, Category category, List<Tag> billTags) {
        List<UUID> tagIds = new ArrayList<>(billTags.size());
        List<String> tagNames = new ArrayList<>(billTags.size());
        for (Tag tag : billTags) {
            tagIds.add(tag.id());
            tagNames.add(tag.name());
        }
        return new BillView(bill.id(), bill.occurredAt(), bill.timePrecision(), bill.type(),
                bill.amountCent(), bill.merchantOrPurpose(), category.id(), category.name(),
                category.colorHex(), tagIds, tagNames, bill.paymentMethod(), bill.note(),
                bill.source(), bill.importBatchId());
    }

    private static String normalizeForMatch(String keyword) {
        return keyword == null ? null : keyword.toLowerCase(Locale.ROOT);
    }
}
