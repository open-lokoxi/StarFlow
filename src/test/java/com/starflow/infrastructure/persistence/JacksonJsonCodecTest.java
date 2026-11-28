package com.starflow.infrastructure.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Settings;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JacksonJsonCodecTest {
    private final JacksonJsonCodec codec = new JacksonJsonCodec();

    @Test
    void roundTripsAllEntitiesAndEscapedText() {
        Bill bill = new Bill(UUID.fromString("44444444-4444-4444-8444-444444444444"), UUID.randomUUID(), 2850,
                BillType.EXPENSE, LocalDateTime.of(2026, 11, 18, 12, 10), TimePrecision.SECOND,
                "午餐 \\ 引号 \" 换行\n第二行", DomainFixtures.category().id(), List.of(DomainFixtures.tag().id()),
                PaymentMethod.WECHAT, "备注\n\\\"", BillSource.MANUAL, null, null,
                DomainFixtures.NOW, DomainFixtures.NOW);
        Settings settings = new Settings(DomainFixtures.settings().lastViewMode(),
                DomainFixtures.settings().lastSelectedDate(), DomainFixtures.settings().lastCalendarMetric(),
                DomainFixtures.category().id(), List.of(DomainFixtures.tag().id()),
                DomainFixtures.settings().defaultIncomeCategoryId(),
                DomainFixtures.settings().defaultExpenseCategoryId());
        AppData original = DomainFixtures.appData(DomainFixtures.category(), List.of(bill),
                List.of(DomainFixtures.tag()), List.of(DomainFixtures.batch()), settings);

        AppData restored = codec.deserialize(codec.serialize(original));

        assertEquals(original, restored);
    }

    @Test
    void writesExactTimeFormatsAndLowerCamelCaseFields() {
        String json = codec.serialize(DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings()));

        assertTrue(json.contains("\"schemaVersion\""));
        assertTrue(json.contains("\"savedAt\":\"2026-11-19T12:00:00\""));
        assertTrue(json.contains("\"lastSelectedDate\":\"2026-11-19\""));
        assertTrue(json.contains("\"scope\":\"EXPENSE\""));
        assertFalse(json.contains("saved_at"));
        assertFalse(json.contains("2026-11-19T04:00:00Z"));
    }

    @Test
    void writesDev07FieldsAndRejectsMissingSubmissionId() {
        AppData data = DomainFixtures.appData(DomainFixtures.category(), List.of(DomainFixtures.bill()),
                List.of(DomainFixtures.tag()), List.of(), DomainFixtures.settings());
        String json = codec.serialize(data);

        assertTrue(json.contains("\"submissionId\""));
        assertTrue(json.contains("\"defaultIncomeCategoryId\""));
        assertTrue(json.contains("\"defaultExpenseCategoryId\""));
        assertFalse(json.contains("sortOrder"));

        String withoutSubmissionId = json.replaceFirst("\"submissionId\":\"[^\"]+\",", "");
        assertThrows(IllegalArgumentException.class, () -> codec.deserialize(withoutSubmissionId));
    }

    @Test
    void rejectsUnknownFieldsMissingFieldsAndNullArrays() {
        String json = codec.serialize(DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(), List.of(), DomainFixtures.settings()));

        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"schemaVersion\"", "\"unexpected\":1,\"schemaVersion\"")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"bills\":[]", "\"bills\":null")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"tags\":[]", "")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"savedAt\":\"2026-11-19T12:00:00\",", "")));
    }

    @Test
    void rejectsMissingNestedFieldsAndNullRequiredValues() {
        String json = codec.serialize(DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(), List.of(), DomainFixtures.settings()));

        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"name\":\"餐饮\",", "")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"lastViewMode\":\"MONTH\"", "\"lastViewMode\":null")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"enabled\":true", "\"enabled\":null")));
    }

    @Test
    void rejectsInvalidDatesEnumsAndReferencesAfterConstruction() {
        String json = codec.serialize(DomainFixtures.appData(DomainFixtures.category(), List.of(),
                List.of(), List.of(), DomainFixtures.settings()));

        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("2026-11-19T12:00:00", "2026-11-19 12:00:00")));
        assertThrows(IllegalArgumentException.class,
                () -> codec.deserialize(json.replace("\"lastViewMode\":\"MONTH\"", "\"lastViewMode\":\"month\"")));
        Bill missingReference = DomainFixtures.bill(UUID.randomUUID(), UUID.randomUUID(), DomainFixtures.zeroTime());
        assertThrows(DomainValidationException.class, () -> codec.deserialize(codec.serialize(
                DomainFixtures.appData(DomainFixtures.category(), List.of(missingReference), List.of(),
                        List.of(), DomainFixtures.settings()))));
    }
}
