package com.starflow.infrastructure.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;

import com.starflow.application.persistence.JsonCodec;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;

public final class JacksonJsonCodec implements JsonCodec {
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final ObjectMapper MAPPER = createMapper();

    @Override
    public String serialize(AppData data) {
        Objects.requireNonNull(data, "data");
        try {
            return MAPPER.writeValueAsString(toJson(data));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("账本无法编码为 JSON。", exception);
        }
    }

    @Override
    public AppData deserialize(String json) {
        if (json == null) {
            throw new IllegalArgumentException("JSON 不能为空。");
        }
        AppDataJson root;
        try {
            root = MAPPER.readValue(json, AppDataJson.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("账本 JSON 无效。", exception);
        }
        AppData data = toDomain(root);
        // AppData 负责实体与名称校验；AppSnapshot 负责 ID 唯一性和引用完整性。
        new AppSnapshot(0, data);
        return data;
    }

    private static ObjectMapper createMapper() {
        SimpleModule strictTimeModule = new SimpleModule("StarFlowStrictTime");
        strictTimeModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DATE_TIME_FORMAT));
        strictTimeModule.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(DATE_TIME_FORMAT));
        strictTimeModule.addSerializer(LocalDate.class, new LocalDateSerializer(DATE_FORMAT));
        strictTimeModule.addDeserializer(LocalDate.class, new LocalDateDeserializer(DATE_FORMAT));

        return JsonMapper.builder()
                // JavaTimeModule provides the base Local* support; the later module fixes exact formats.
                .addModule(new JavaTimeModule())
                .addModule(strictTimeModule)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
    }

    private static AppDataJson toJson(AppData data) {
        return new AppDataJson(data.schemaVersion(), data.savedAt(),
                data.bills().stream().map(JacksonJsonCodec::toJson).toList(),
                data.categories().stream().map(JacksonJsonCodec::toJson).toList(),
                data.tags().stream().map(JacksonJsonCodec::toJson).toList(),
                data.importBatches().stream().map(JacksonJsonCodec::toJson).toList(),
                toJson(data.settings()));
    }

    private static BillJson toJson(Bill value) {
        return new BillJson(value.id(), value.submissionId(), value.amountCent(), value.type(), value.occurredAt(),
                value.timePrecision(), value.merchantOrPurpose(), value.categoryId(), value.tagIds(),
                value.paymentMethod(), value.note(), value.source(), value.importBatchId(),
                value.dedupKey(), value.createdAt(), value.updatedAt());
    }

    private static CategoryJson toJson(Category value) {
        return new CategoryJson(value.id(), value.name(), value.scope(), value.iconKey(),
                value.colorHex(), value.enabled(), value.builtIn(),
                value.createdAt(), value.updatedAt());
    }

    private static TagJson toJson(Tag value) {
        return new TagJson(value.id(), value.name(), value.colorHex(), value.enabled(),
                value.createdAt(), value.updatedAt());
    }

    private static ImportBatchJson toJson(ImportBatch value) {
        return new ImportBatchJson(value.id(), value.platform(), value.fileName(), value.fileType(),
                value.importedAt(), value.totalRows(), value.acceptedRows(), value.duplicateRows(),
                value.invalidRows(), value.skippedRows(), value.status());
    }

    private static SettingsJson toJson(Settings value) {
        return new SettingsJson(value.lastViewMode(), value.lastSelectedDate(),
                value.lastCalendarMetric(), value.lastCategoryId(), value.lastTagIds(),
                value.defaultIncomeCategoryId(), value.defaultExpenseCategoryId());
    }

    private static AppData toDomain(AppDataJson value) {
        requirePresent(value, "根对象");
        requirePresent(value.schemaVersion(), "schemaVersion");
        requirePresent(value.savedAt(), "savedAt");
        requirePresent(value.bills(), "bills");
        requirePresent(value.categories(), "categories");
        requirePresent(value.tags(), "tags");
        requirePresent(value.importBatches(), "importBatches");
        requirePresent(value.settings(), "settings");
        return new AppData(value.schemaVersion(), value.savedAt(),
                transformList(value.bills(), JacksonJsonCodec::toDomain, "bills"),
                transformList(value.categories(), JacksonJsonCodec::toDomain, "categories"),
                transformList(value.tags(), JacksonJsonCodec::toDomain, "tags"),
                transformList(value.importBatches(), JacksonJsonCodec::toDomain, "importBatches"),
                toDomain(value.settings()));
    }

    private static Bill toDomain(BillJson value) {
        requirePresent(value, "bill");
        requirePresent(value.id(), "bill.id");
        requirePresent(value.submissionId(), "bill.submissionId");
        requirePresent(value.amountCent(), "bill.amountCent");
        requirePresent(value.type(), "bill.type");
        requirePresent(value.occurredAt(), "bill.occurredAt");
        requirePresent(value.timePrecision(), "bill.timePrecision");
        requirePresent(value.merchantOrPurpose(), "bill.merchantOrPurpose");
        requirePresent(value.categoryId(), "bill.categoryId");
        requirePresent(value.tagIds(), "bill.tagIds");
        requirePresent(value.paymentMethod(), "bill.paymentMethod");
        requirePresent(value.note(), "bill.note");
        requirePresent(value.source(), "bill.source");

        requirePresent(value.createdAt(), "bill.createdAt");
        requirePresent(value.updatedAt(), "bill.updatedAt");
        return new Bill(value.id(), value.submissionId(), value.amountCent(), value.type(), value.occurredAt(),
                value.timePrecision(), value.merchantOrPurpose(), value.categoryId(), value.tagIds(),
                value.paymentMethod(), value.note(), value.source(), value.importBatchId(),
                value.dedupKey(), value.createdAt(), value.updatedAt());
    }

    private static Category toDomain(CategoryJson value) {
        requirePresent(value, "category");
        requirePresent(value.id(), "category.id");
        requirePresent(value.name(), "category.name");
        requirePresent(value.scope(), "category.scope");
        requirePresent(value.iconKey(), "category.iconKey");
        requirePresent(value.colorHex(), "category.colorHex");
        requirePresent(value.enabled(), "category.enabled");
        requirePresent(value.builtIn(), "category.builtIn");
        requirePresent(value.createdAt(), "category.createdAt");
        requirePresent(value.updatedAt(), "category.updatedAt");
        return new Category(value.id(), value.name(), value.scope(), value.iconKey(),
                value.colorHex(), value.enabled(), value.builtIn(),
                value.createdAt(), value.updatedAt());
    }

    private static Tag toDomain(TagJson value) {
        requirePresent(value, "tag");
        requirePresent(value.id(), "tag.id");
        requirePresent(value.name(), "tag.name");
        requirePresent(value.colorHex(), "tag.colorHex");
        requirePresent(value.enabled(), "tag.enabled");
        requirePresent(value.createdAt(), "tag.createdAt");
        requirePresent(value.updatedAt(), "tag.updatedAt");
        return new Tag(value.id(), value.name(), value.colorHex(), value.enabled(),
                value.createdAt(), value.updatedAt());
    }

    private static ImportBatch toDomain(ImportBatchJson value) {
        requirePresent(value, "importBatch");
        requirePresent(value.id(), "importBatch.id");
        requirePresent(value.platform(), "importBatch.platform");
        requirePresent(value.fileName(), "importBatch.fileName");
        requirePresent(value.fileType(), "importBatch.fileType");
        requirePresent(value.importedAt(), "importBatch.importedAt");
        requirePresent(value.totalRows(), "importBatch.totalRows");
        requirePresent(value.acceptedRows(), "importBatch.acceptedRows");
        requirePresent(value.duplicateRows(), "importBatch.duplicateRows");
        requirePresent(value.invalidRows(), "importBatch.invalidRows");
        requirePresent(value.skippedRows(), "importBatch.skippedRows");
        requirePresent(value.status(), "importBatch.status");
        return new ImportBatch(value.id(), value.platform(), value.fileName(), value.fileType(),
                value.importedAt(), value.totalRows(), value.acceptedRows(), value.duplicateRows(),
                value.invalidRows(), value.skippedRows(), value.status());
    }

    private static Settings toDomain(SettingsJson value) {
        requirePresent(value, "settings");
        requirePresent(value.lastViewMode(), "settings.lastViewMode");
        requirePresent(value.lastSelectedDate(), "settings.lastSelectedDate");
        requirePresent(value.lastCalendarMetric(), "settings.lastCalendarMetric");
        requirePresent(value.lastTagIds(), "settings.lastTagIds");
        requirePresent(value.defaultIncomeCategoryId(), "settings.defaultIncomeCategoryId");
        requirePresent(value.defaultExpenseCategoryId(), "settings.defaultExpenseCategoryId");
        return new Settings(value.lastViewMode(), value.lastSelectedDate(),
                value.lastCalendarMetric(), value.lastCategoryId(), value.lastTagIds(),
                value.defaultIncomeCategoryId(), value.defaultExpenseCategoryId());
    }

    private static <T, R> List<R> transformList(List<T> values, Function<T, R> mapper, String field) {
        return values.stream().map(value -> {
            requirePresent(value, field);
            return mapper.apply(value);
        }).toList();
    }

    private static void requirePresent(Object value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " 不能缺失或为 null。");
        }
    }
}
