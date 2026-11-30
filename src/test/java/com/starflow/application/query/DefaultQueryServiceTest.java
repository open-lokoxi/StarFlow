package com.starflow.application.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.statistics.DateRange;
import com.starflow.support.QueryFixtures;

class DefaultQueryServiceTest {
    private static final String ID_A = "44444444-4444-4444-8444-444444444401";
    private static final String ID_B = "44444444-4444-4444-8444-444444444402";
    private static final String ID_C = "44444444-4444-4444-8444-444444444403";
    private static final String ID_D = "44444444-4444-4444-8444-444444444404";

    private final QueryService service = new DefaultQueryService();

    @Test
    void sortsByOccurredAtThenCreatedAtDescending() {
        Bill later = QueryFixtures.bill().id(ID_A)
                .occurredAt(LocalDateTime.of(2026, 11, 18, 12, 10))
                .createdAt(LocalDateTime.of(2026, 11, 18, 12, 15)).build();
        Bill earlierCreated = QueryFixtures.bill().id(ID_B)
                .occurredAt(LocalDateTime.of(2026, 11, 18, 12, 10))
                .createdAt(LocalDateTime.of(2026, 11, 18, 9, 0)).build();
        Bill previousDay = QueryFixtures.bill().id(ID_C)
                .occurredAt(LocalDateTime.of(2026, 11, 17, 23, 59)).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(earlierCreated, previousDay, later));

        assertEquals(List.of(uuidOf(ID_A), uuidOf(ID_B), uuidOf(ID_C)),
                queryIds(snapshot, BillQuery.none(), null, null));
    }

    @Test
    void breaksFullSortTieByBillId() {
        LocalDateTime moment = LocalDateTime.of(2026, 11, 18, 12, 10);
        Bill second = QueryFixtures.bill().id(ID_B).occurredAt(moment).createdAt(moment).build();
        Bill first = QueryFixtures.bill().id(ID_A).occurredAt(moment).createdAt(moment).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(second, first));

        assertEquals(List.of(uuidOf(ID_A), uuidOf(ID_B)),
                queryIds(snapshot, BillQuery.none(), null, null));
    }

    @Test
    void filtersByBillType() {
        Bill expense = QueryFixtures.bill().id(ID_A).build();
        Bill income = QueryFixtures.bill().id(ID_B).type(BillType.INCOME)
                .category(QueryFixtures.SALARY).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(expense, income));

        List<UUID> ids = queryIds(snapshot,
                new BillQuery(BillType.INCOME, null, List.of(), null, null), null, null);

        assertEquals(List.of(uuidOf(ID_B)), ids);
    }

    @Test
    void filtersByCategory() {
        Bill food = QueryFixtures.bill().id(ID_A).build();
        Bill shopping = QueryFixtures.bill().id(ID_B).category(QueryFixtures.SHOPPING).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(food, shopping));

        List<UUID> ids = queryIds(snapshot,
                new BillQuery(null, QueryFixtures.SHOPPING, List.of(), null, null), null, null);

        assertEquals(List.of(uuidOf(ID_B)), ids);
    }

    @Test
    void matchesBillsContainingAnySelectedTag() {
        Bill campus = QueryFixtures.bill().id(ID_A).tags(QueryFixtures.CAMPUS_TAG).build();
        Bill travel = QueryFixtures.bill().id(ID_B).tags(QueryFixtures.TRAVEL_TAG).build();
        Bill untagged = QueryFixtures.bill().id(ID_C).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(campus, travel, untagged));

        List<UUID> ids = queryIds(snapshot, new BillQuery(null, null,
                List.of(QueryFixtures.PART_TIME_TAG, QueryFixtures.CAMPUS_TAG), null, null),
                null, null);

        assertEquals(List.of(uuidOf(ID_A)), ids);
    }

    @Test
    void filtersByImportBatchAndKeepsSource() {
        Bill manual = QueryFixtures.bill().id(ID_A).build();
        Bill imported = QueryFixtures.bill().id(ID_B).importSource(BillSource.ALIPAY).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(manual, imported));

        List<BillView> views = service.query(snapshot, new BillQuery(null, null, List.of(),
                null, QueryFixtures.ALIPAY_BATCH), null, null);

        assertEquals(1, views.size());
        assertEquals(uuidOf(ID_B), views.get(0).id());
        assertEquals(BillSource.ALIPAY, views.get(0).source());
        assertEquals(QueryFixtures.ALIPAY_BATCH, views.get(0).importBatchId());
    }

    @Test
    void appliesRangeWithInclusiveStartAndExclusiveEnd() {
        Bill before = QueryFixtures.bill().id(ID_A)
                .occurredAt(LocalDateTime.of(2026, 11, 17, 23, 59)).build();
        Bill start = QueryFixtures.bill().id(ID_B)
                .occurredAt(LocalDateTime.of(2026, 11, 18, 0, 0)).build();
        Bill end = QueryFixtures.bill().id(ID_C)
                .occurredAt(LocalDateTime.of(2026, 11, 19, 0, 0)).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(before, start, end));

        DateRange range = new DateRange(LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 19));

        assertEquals(List.of(uuidOf(ID_B)), queryIds(snapshot, BillQuery.none(), range, null));
    }

    @Test
    void treatsDateOnlyBillsByTheirDayAndKeepsPrecision() {
        Bill dateOnly = QueryFixtures.bill().id(ID_A).dateOnly(QueryFixtures.NOV_16).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(dateOnly));

        DateRange range = new DateRange(QueryFixtures.NOV_16, QueryFixtures.NOV_17);
        List<BillView> views = service.query(snapshot, BillQuery.none(), range, null);

        assertEquals(1, views.size());
        assertEquals(TimePrecision.DATE, views.get(0).timePrecision());
        assertEquals(LocalDateTime.of(2026, 11, 16, 0, 0), views.get(0).occurredAt());
    }

    @Test
    void intersectsTemporaryTypeWithPublicTypeFilter() {
        Bill expense = QueryFixtures.bill().id(ID_A).build();
        Bill income = QueryFixtures.bill().id(ID_B).type(BillType.INCOME)
                .category(QueryFixtures.SALARY).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(expense, income));
        DateRange range = new DateRange(QueryFixtures.NOV_17, QueryFixtures.NOV_19);
        BillQuery expenseQuery = new BillQuery(BillType.EXPENSE, null, List.of(), null, null);

        assertTrue(queryIds(snapshot, expenseQuery, range, BillType.INCOME).isEmpty());
        assertEquals(List.of(uuidOf(ID_A)),
                queryIds(snapshot, expenseQuery, range, BillType.EXPENSE));
        assertEquals(List.of(uuidOf(ID_B)),
                queryIds(snapshot, BillQuery.none(), range, BillType.INCOME));
    }

    @Test
    void matchesKeywordAcrossPurposeNoteCategoryAndTagNames() {
        LocalDateTime base = LocalDateTime.of(2026, 11, 18, 8, 0);
        Bill purpose = QueryFixtures.bill().id(ID_A).merchant("校园午餐")
                .category(QueryFixtures.SHOPPING).occurredAt(base.plusHours(4)).build();
        Bill note = QueryFixtures.bill().id(ID_B).merchant("咖啡").note("校园卡充值")
                .category(QueryFixtures.SHOPPING).occurredAt(base.plusHours(3)).build();
        Bill category = QueryFixtures.bill().id(ID_C).merchant("外卖")
                .occurredAt(base.plusHours(2)).build();
        Bill tag = QueryFixtures.bill().id(ID_D).merchant("书").category(QueryFixtures.SHOPPING)
                .tags(QueryFixtures.CAMPUS_TAG).occurredAt(base.plusHours(1)).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(purpose, note, category, tag));

        assertEquals(List.of(uuidOf(ID_A), uuidOf(ID_B), uuidOf(ID_D)),
                queryIds(snapshot, keywordQuery("校园"), null, null));
        assertEquals(List.of(uuidOf(ID_C)), queryIds(snapshot, keywordQuery("餐饮"), null, null));
    }

    @Test
    void ignoresKeywordCaseAndSurroundingWhitespace() {
        Bill lower = QueryFixtures.bill().id(ID_A).merchant("Starbucks").build();
        Bill upper = QueryFixtures.bill().id(ID_B).merchant("STARBUCKS COFFEE").build();
        Bill other = QueryFixtures.bill().id(ID_C).merchant("便利店").build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(lower, upper, other));

        assertEquals(List.of(uuidOf(ID_A), uuidOf(ID_B)),
                queryIds(snapshot, keywordQuery("  starbucks "), null, null));
    }

    @Test
    void returnsEmptyWhenFiltersCannotMatch() {
        Bill expense = QueryFixtures.bill().id(ID_A).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(expense));
        BillQuery incompatibleType = new BillQuery(BillType.INCOME, QueryFixtures.FOOD,
                List.of(), null, null);
        DateRange beforeFirstBill = new DateRange(QueryFixtures.NOV_16, QueryFixtures.NOV_17);

        assertTrue(queryIds(snapshot, incompatibleType, null, null).isEmpty());
        assertTrue(queryIds(snapshot, BillQuery.none(), beforeFirstBill, null).isEmpty());
    }

    @Test
    void resolvesCategoryAndTagDisplayFieldsInDisplayNameOrder() {
        Bill bill = QueryFixtures.bill().id(ID_A)
                .tags(QueryFixtures.TRAVEL_TAG, QueryFixtures.CAMPUS_TAG).build();
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(bill));

        BillView view = service.query(snapshot, BillQuery.none(), null, null).get(0);

        assertEquals("餐饮", view.categoryName());
        assertEquals("#B97559", view.categoryColorHex());
        assertEquals(List.of("旅行", "校园生活"), view.tagNames());
        assertEquals(List.of(QueryFixtures.TRAVEL_TAG, QueryFixtures.CAMPUS_TAG), view.tagIds());
    }

    @Test
    void returnsImmutableResultList() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of(QueryFixtures.bill().id(ID_A).build()));

        List<BillView> views = service.query(snapshot, BillQuery.none(), null, null);

        assertThrows(UnsupportedOperationException.class, views::clear);
    }

    @Test
    void rejectsNullSnapshotOrQuery() {
        AppSnapshot snapshot = QueryFixtures.snapshot(List.of());

        assertThrows(NullPointerException.class,
                () -> service.query(null, BillQuery.none(), null, null));
        assertThrows(NullPointerException.class,
                () -> service.query(snapshot, null, null, null));
    }

    private List<UUID> queryIds(AppSnapshot snapshot, BillQuery query, DateRange range,
                                BillType temporaryType) {
        return service.query(snapshot, query, range, temporaryType).stream()
                .map(BillView::id)
                .toList();
    }

    private static BillQuery keywordQuery(String keyword) {
        return new BillQuery(null, null, List.of(), keyword, null);
    }

    private static UUID uuidOf(String value) {
        return UUID.fromString(value);
    }
}
