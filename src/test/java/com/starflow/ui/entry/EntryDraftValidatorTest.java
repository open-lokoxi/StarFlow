package com.starflow.ui.entry;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryDraftValidatorTest {
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-11-19T08:00:00Z"), ZoneOffset.UTC);

    @Test
    void acceptsValidDraftWithOptionalTime() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12.30", "2026-11-19", "08:30:00", "校园午餐", FIXED_CLOCK);

        assertTrue(result.isValid());
    }

    @Test
    void acceptsValidDraftWithoutTime() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "0.01", "2026-01-01", "", "早餐", FIXED_CLOCK);

        assertTrue(result.isValid());
    }

    @Test
    void rejectsInvalidAmountAndKeepsDraftInView() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12.345", "2026-11-19", "", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.amountError().isEmpty());
    }

    @Test
    void rejectsMissingPurpose() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "", "   ", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.purposeError().isEmpty());
    }

    @Test
    void rejectsFutureDate() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-20", "", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.dateError().isEmpty());
    }

    @Test
    void rejectsInvalidDateFormat() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026/11/19", "", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.dateError().isEmpty());
    }

    @Test
    void rejectsInvalidTimeFormat() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "8:30", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.timeError().isEmpty());
    }

    @Test
    void rejectsTimeWithoutSeconds() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "08:30", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.timeError().isEmpty());
    }

    @Test
    void rejectsTimeWithFractionalSeconds() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "08:30:15.5", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.timeError().isEmpty());
    }

    @Test
    void rejectsOutOfRangeTime() {
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "24:00:00", "午餐", FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.timeError().isEmpty());
    }

    @Test
    void acceptsPurposeWithOneHundredCodePoints() {
        String purpose = "记".repeat(100);
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "", purpose, FIXED_CLOCK);

        assertTrue(result.isValid());
    }

    @Test
    void rejectsPurposeLongerThanOneHundredCodePoints() {
        String purpose = "记".repeat(101);
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "", purpose, FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.purposeError().isEmpty());
    }

    @Test
    void acceptsNoteWithFiveHundredCodePoints() {
        String note = "备".repeat(500);
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "", "午餐", note, FIXED_CLOCK);

        assertTrue(result.isValid());
    }

    @Test
    void rejectsNoteLongerThanFiveHundredCodePoints() {
        String note = "备".repeat(501);
        EntryDraftValidator.ValidationResult result = EntryDraftValidator.validate(
                "12", "2026-11-19", "", "午餐", note, FIXED_CLOCK);

        assertFalse(result.isValid());
        assertFalse(result.noteError().isEmpty());
    }
}
