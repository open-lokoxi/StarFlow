package com.starflow.ui.entry;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

import com.starflow.application.result.Result;
import com.starflow.domain.validation.Money;

public final class EntryDraftValidator {
    private static final DateTimeFormatter STRICT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private EntryDraftValidator() {
    }

    public static ValidationResult validate(String amount, String date, String time,
                                            String purpose, Clock clock) {
        return validate(amount, date, time, purpose, "", clock);
    }

    public static ValidationResult validate(String amount, String date, String time,
                                            String purpose, String note, Clock clock) {
        ValidationResult.Builder result = new ValidationResult.Builder();

        try {
            Money.parseCent(amount);
        } catch (IllegalArgumentException exception) {
            result.amountError(exception.getMessage());
        }

        try {
            LocalDate parsedDate = LocalDate.parse(date);
            if (parsedDate.isAfter(LocalDate.now(clock.withZone(ZoneId.systemDefault())))) {
                result.dateError("日期不能晚于今天。");
            }
        } catch (DateTimeParseException exception) {
            result.dateError("日期格式应为 yyyy-MM-dd。");
        }

        if (time != null && !time.isBlank()) {
            try {
                LocalTime.parse(time, STRICT_TIME_FORMAT);
            } catch (DateTimeParseException exception) {
                result.timeError("时间格式应为 HH:mm:ss；留空表示只记录日期。");
            }
        }

        String trimmedPurpose = purpose == null ? "" : purpose.trim();
        if (trimmedPurpose.isEmpty()) {
            result.purposeError("用途不能为空。");
        } else if (trimmedPurpose.codePointCount(0, trimmedPurpose.length()) > 100) {
            result.purposeError("用途最多 100 个字符。");
        }

        String trimmedNote = note == null ? "" : note.strip();
        if (trimmedNote.codePointCount(0, trimmedNote.length()) > 500) {
            result.noteError("备注最多 500 个字符。");
        }

        return result.build();
    }

    public static ValidationResult fromFailure(Result.Failure<?> failure) {
        java.util.Objects.requireNonNull(failure, "failure");
        String amountError = "";
        String dateError = "";
        String timeError = "";
        String purposeError = "";
        String noteError = "";
        for (var fieldError : failure.fieldErrors()) {
            switch (fieldError.field()) {
                case "amount", "amountCent" -> amountError = fieldError.message();
                case "occurredAt", "date" -> dateError = fieldError.message();
                case "time", "timePrecision" -> timeError = fieldError.message();
                case "merchantOrPurpose", "purpose" -> purposeError = fieldError.message();
                case "note" -> noteError = fieldError.message();
                default -> { }
            }
        }
        return new ValidationResult(amountError, dateError, timeError, purposeError, noteError);
    }

    public record ValidationResult(String amountError, String dateError,
                                   String timeError, String purposeError, String noteError) {
        public boolean isValid() {
            return amountError.isEmpty() && dateError.isEmpty()
                    && timeError.isEmpty() && purposeError.isEmpty() && noteError.isEmpty();
        }

        private static final class Builder {
            private String amountError = "";
            private String dateError = "";
            private String timeError = "";
            private String purposeError = "";
            private String noteError = "";

            private void amountError(String message) {
                amountError = message;
            }

            private void dateError(String message) {
                dateError = message;
            }

            private void timeError(String message) {
                timeError = message;
            }

            private void purposeError(String message) {
                purposeError = message;
            }

            private void noteError(String message) {
                noteError = message;
            }

            private ValidationResult build() {
                return new ValidationResult(amountError, dateError, timeError, purposeError,
                        noteError);
            }
        }
    }
}
