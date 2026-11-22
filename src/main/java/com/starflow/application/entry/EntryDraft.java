package com.starflow.application.entry;

import java.util.Objects;

import com.starflow.domain.enums.BillType;

/** Incomplete user input for one not-yet-submitted bill. */
public record EntryDraft(
        BillType type,
        String amount,
        String date,
        String time,
        String purpose,
        String paymentMethod,
        String note) {

    public EntryDraft {
        Objects.requireNonNull(type, "type");
        amount = normalize(amount);
        date = normalize(date);
        time = normalize(time);
        purpose = normalize(purpose);
        paymentMethod = normalize(paymentMethod);
        note = normalize(note);
    }

    private static String normalize(String value) {
        return value == null ? "" : value;
    }
}
