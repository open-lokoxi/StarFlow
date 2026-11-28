package com.starflow.application.result;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.starflow.application.commit.NotificationFailure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSuccessTest {

    @Test
    void distinguishesCommittedAndIdempotentResults() {
        String value = UUID.randomUUID().toString();
        List<NotificationFailure> warnings = new ArrayList<>();
        warnings.add(new NotificationFailure(0, new IllegalStateException("listener")));

        CommandSuccess<String> committed = CommandSuccess.committed(value, 3, warnings);
        CommandSuccess<String> existing = CommandSuccess.alreadyApplied(value, 3);

        assertTrue(committed.committed());
        assertEquals(1, committed.warnings().size());
        assertFalse(existing.committed());
        assertTrue(existing.warnings().isEmpty());
    }

    @Test
    void rejectsInvalidRevisionAndCopiesWarnings() {
        String value = UUID.randomUUID().toString();
        assertThrows(IllegalArgumentException.class, () -> new CommandSuccess<>(value, -1, true, List.of()));
        List<NotificationFailure> warnings = new ArrayList<>();
        CommandSuccess<String> result = CommandSuccess.committed(value, 0, warnings);
        warnings.add(new NotificationFailure(0, new IllegalStateException("late")));
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void allowsNullValueForVoidCommands() {
        CommandSuccess<Void> result = CommandSuccess.committed(null, 2, List.of());

        assertEquals(null, result.value());
        assertEquals(2, result.revision());
        assertTrue(result.committed());
    }
}
