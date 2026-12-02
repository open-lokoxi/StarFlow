package com.starflow.application.query;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.statistics.DateRange;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DefaultQueryServiceTest {
    @Test
    void combinesOrWithinDimensionsAndAndAcrossDimensions() {
        Category expense = DomainFixtures.category();
        Category income = DomainFixtures.incomeCategory();
        Bill first = bill(UUID.randomUUID(), expense.id(), 1000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 9, 0), "咖啡");
        Bill second = bill(UUID.randomUUID(), expense.id(), 2000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 10, 0), "午餐");
        Bill third = bill(UUID.randomUUID(), income.id(), 5000, BillType.INCOME,
                LocalDateTime.of(2026, 11, 3, 10, 0), "工资");
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW,
                List.of(first, second, third), List.of(DomainFixtures.defaultCategory(), expense, income),
                List.of(DomainFixtures.tag()), List.of(), settings());
        AppSnapshot snapshot = new AppSnapshot(1, data, DomainFixtures.CLOCK);

        BillQuery query = new BillQuery(Set.of(BillType.EXPENSE),
                Set.of(expense.id()), Set.of(), "午", null);
        List<BillView> result = new DefaultQueryService().query(snapshot, query,
                new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)),
                BillSortKey.AMOUNT_DESC);

        assertEquals(List.of(second.id()), result.stream().map(BillView::id).toList());
    }

    @Test
    void amountSortIsStableAndUsesOccurredAtFallback() {
        Category expense = DomainFixtures.category();
        Bill small = bill(UUID.fromString("10000000-0000-4000-8000-000000000001"),
                expense.id(), 1000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 1, 9, 0), "a");
        Bill sameAmountEarlier = bill(UUID.fromString("10000000-0000-4000-8000-000000000002"),
                expense.id(), 2000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 1, 8, 0), "b");
        Bill sameAmountLater = bill(UUID.fromString("10000000-0000-4000-8000-000000000003"),
                expense.id(), 2000, BillType.EXPENSE,
                LocalDateTime.of(2026, 11, 2, 8, 0), "c");
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW,
                List.of(small, sameAmountEarlier, sameAmountLater),
                List.of(DomainFixtures.defaultCategory(), expense), List.of(), List.of(), settings());
        AppSnapshot snapshot = new AppSnapshot(1, data, DomainFixtures.CLOCK);

        List<BillView> result = new DefaultQueryService().query(snapshot, BillQuery.none(), null,
                BillSortKey.AMOUNT_DESC);

        assertEquals(List.of(sameAmountLater.id(), sameAmountEarlier.id(), small.id()),
                result.stream().map(BillView::id).toList());
    }

    private static Settings settings() {
        return Settings.defaults(DomainFixtures.NOW.toLocalDate(), DomainFixtures.defaultCategory().id());
    }

    private static Bill bill(UUID id, UUID categoryId, long amount, BillType type,
                             LocalDateTime occurredAt, String purpose) {
        return new Bill(id, UUID.randomUUID(), amount, type, occurredAt, TimePrecision.SECOND,
                purpose, categoryId, List.of(), PaymentMethod.WECHAT, "", BillSource.MANUAL,
                null, null, DomainFixtures.NOW, DomainFixtures.NOW);
    }
}
