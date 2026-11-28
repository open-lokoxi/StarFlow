package com.starflow.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;

public final class DomainFixtures {
    public static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-19T04:00:00Z"), ZoneId.of("Asia/Shanghai"));
    public static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private DomainFixtures() {
    }

    public static Category category() {
        return new Category(UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "餐饮", CategoryScope.EXPENSE, "utensils", "#B97559", true, false, NOW, NOW);
    }

    public static Category incomeCategory() {
        return new Category(UUID.fromString("11111111-1111-4111-8111-111111111112"),
                "工资", CategoryScope.INCOME, "wallet", "#4D8061", true, false, NOW, NOW);
    }

    public static Category defaultCategory() {
        return new Category(UUID.fromString("11111111-1111-4111-8111-111111111113"),
                "默认分类", CategoryScope.BOTH, "inbox", "#777777", true, true, NOW, NOW);
    }

    public static Tag tag() {
        return new Tag(UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "校园生活", "#65846A", true, NOW, NOW);
    }

    public static Bill bill() {
        return bill(UUID.fromString("44444444-4444-4444-8444-444444444444"),
                category().id(), LocalDateTime.of(2026, 11, 18, 12, 10));
    }

    public static Bill bill(UUID id, UUID categoryId, LocalDateTime occurredAt) {
        return new Bill(id, UUID.randomUUID(), 2850L, BillType.EXPENSE, occurredAt, TimePrecision.SECOND,
                "校园午餐", categoryId, List.of(tag().id()), PaymentMethod.WECHAT, "与同学用餐",
                BillSource.MANUAL, null, null, NOW, NOW);
    }

    public static ImportBatch batch() {
        return new ImportBatch(UUID.fromString("33333333-3333-4333-8333-333333333333"),
                BillSource.ALIPAY, "demo-alipay.csv", com.starflow.domain.enums.ImportFileType.CSV,
                NOW, 1, 1, 0, 0, 0, com.starflow.domain.enums.ImportStatus.SUCCESS);
    }

    public static AppData appData(Category category, List<Bill> bills, List<Tag> tags,
                                  List<ImportBatch> batches, Settings settings) {
        return new AppData(AppData.CURRENT_SCHEMA_VERSION, NOW, bills,
                List.of(defaultCategory(), category), tags,
                batches, settings);
    }

    public static Settings settings() {
        return Settings.defaults(NOW.toLocalDate(), defaultCategory().id());
    }

    public static Clock fixedClockAt(LocalDateTime dateTime) {
        return Clock.fixed(dateTime.atZone(ZONE).toInstant(), ZONE);
    }

    public static LocalDateTime zeroTime() {
        return LocalDateTime.of(2026, 11, 18, 0, 0);
    }

    public static ZoneOffset offset() {
        return ZONE.getRules().getStandardOffset(Instant.parse("2026-01-01T00:00:00Z"));
    }
}
