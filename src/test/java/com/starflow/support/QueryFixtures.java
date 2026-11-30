package com.starflow.support;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.ImportFileType;
import com.starflow.domain.enums.ImportStatus;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;

/**
 * 查询与统计测试使用的虚构夹具：固定时钟、固定 ID、固定金额，可手算核对。
 * 不涉及真实账本，也不随应用启动生成任何账单。
 */
public final class QueryFixtures {
    public static final Clock CLOCK = DomainFixtures.CLOCK;
    public static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

    public static final UUID FOOD = UUID.fromString("11111111-1111-4111-8111-111111111111");
    public static final UUID SALARY = UUID.fromString("11111111-1111-4111-8111-111111111112");
    public static final UUID SHOPPING = UUID.fromString("11111111-1111-4111-8111-111111111113");
    public static final UUID DEFAULT_CATEGORY = UUID.fromString("11111111-1111-4111-8111-111111111110");

    public static final UUID CAMPUS_TAG = UUID.fromString("22222222-2222-4222-8222-222222222221");
    public static final UUID PART_TIME_TAG = UUID.fromString("22222222-2222-4222-8222-222222222222");
    public static final UUID TRAVEL_TAG = UUID.fromString("22222222-2222-4222-8222-222222222223");

    public static final UUID ALIPAY_BATCH = UUID.fromString("33333333-3333-4333-8333-333333333331");

    public static final LocalDate NOV_16 = LocalDate.of(2026, 11, 16);
    public static final LocalDate NOV_17 = LocalDate.of(2026, 11, 17);
    public static final LocalDate NOV_18 = LocalDate.of(2026, 11, 18);
    public static final LocalDate NOV_19 = LocalDate.of(2026, 11, 19);

    private QueryFixtures() {
    }

    public static AppSnapshot snapshot(List<Bill> bills) {
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, NOW, bills,
                List.of(defaultCategory(), food(), salary(), shopping()),
                List.of(campusTag(), partTimeTag(), travelTag()),
                List.of(alipayBatch()), Settings.defaults(NOW.toLocalDate(), DEFAULT_CATEGORY));
        return new AppSnapshot(0, data, CLOCK);
    }

    public static Category defaultCategory() {
        return new Category(DEFAULT_CATEGORY, "默认分类", CategoryScope.BOTH, "inbox", "#777777",
                true, true, NOW, NOW);
    }

    public static Category food() {
        return new Category(FOOD, "餐饮", CategoryScope.EXPENSE, "utensils", "#B97559",
                true, false, NOW, NOW);
    }

    public static Category salary() {
        return new Category(SALARY, "工资", CategoryScope.INCOME, "wallet", "#4D8061",
                true, false, NOW, NOW);
    }

    public static Category shopping() {
        return new Category(SHOPPING, "购物", CategoryScope.EXPENSE, "bag", "#7A6BB9",
                true, false, NOW, NOW);
    }

    public static Tag campusTag() {
        return new Tag(CAMPUS_TAG, "校园生活", "#65846A", true, NOW, NOW);
    }

    public static Tag partTimeTag() {
        return new Tag(PART_TIME_TAG, "兼职", "#B97559", true, NOW, NOW);
    }

    public static Tag travelTag() {
        return new Tag(TRAVEL_TAG, "旅行", "#4D8061", true, NOW, NOW);
    }

    public static ImportBatch alipayBatch() {
        return new ImportBatch(ALIPAY_BATCH, BillSource.ALIPAY, "demo-alipay.csv",
                ImportFileType.CSV, NOW, 1, 1, 0, 0, 0, ImportStatus.SUCCESS);
    }

    public static BillBuilder bill() {
        return new BillBuilder();
    }

    /**
     * 发票据构造器，默认是一笔支出，只覆盖需要变化的字段。
     */
    public static final class BillBuilder {
        private UUID id = UUID.randomUUID();
        private UUID submissionId = UUID.randomUUID();
        private long amountCent = 1000L;
        private BillType type = BillType.EXPENSE;
        private LocalDateTime occurredAt = LocalDateTime.of(2026, 11, 18, 12, 10);
        private TimePrecision timePrecision = TimePrecision.SECOND;
        private String merchantOrPurpose = "测试用途";
        private UUID categoryId = FOOD;
        private List<UUID> tagIds = List.of();
        private PaymentMethod paymentMethod = PaymentMethod.WECHAT;
        private String note = "";
        private BillSource source = BillSource.MANUAL;
        private UUID importBatchId;
        private LocalDateTime createdAt = NOW;

        private BillBuilder() {
        }

        public BillBuilder id(String value) {
            this.id = UUID.fromString(value);
            return this;
        }

        public BillBuilder amountCent(long value) {
            this.amountCent = value;
            return this;
        }

        public BillBuilder type(BillType value) {
            this.type = value;
            return this;
        }

        public BillBuilder occurredAt(LocalDateTime value) {
            this.occurredAt = value;
            return this;
        }

        public BillBuilder dateOnly(LocalDate value) {
            this.occurredAt = value.atStartOfDay();
            this.timePrecision = TimePrecision.DATE;
            return this;
        }

        public BillBuilder merchant(String value) {
            this.merchantOrPurpose = value;
            return this;
        }

        public BillBuilder category(UUID value) {
            this.categoryId = value;
            return this;
        }

        public BillBuilder tags(UUID... values) {
            this.tagIds = List.of(values);
            return this;
        }

        public BillBuilder note(String value) {
            this.note = value;
            return this;
        }

        public BillBuilder paymentMethod(PaymentMethod value) {
            this.paymentMethod = value;
            return this;
        }

        public BillBuilder importSource(BillSource value) {
            this.source = value;
            this.importBatchId = ALIPAY_BATCH;
            return this;
        }

        public BillBuilder createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        public Bill build() {
            return new Bill(id, submissionId, amountCent, type, occurredAt, timePrecision, merchantOrPurpose,
                    categoryId, tagIds, paymentMethod, note, source, importBatchId, null,
                    createdAt, createdAt);
        }
    }
}
