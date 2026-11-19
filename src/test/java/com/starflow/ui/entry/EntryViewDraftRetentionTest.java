package com.starflow.ui.entry;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntryViewDraftRetentionTest {
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-11-19T08:00:00Z"), ZoneOffset.UTC);

    @Test
    void keepsDraftWhenPageIsSwitchedAwayAndBack() {
        EntryView entryView = onEventDispatchThread(() -> new EntryView(FIXED_CLOCK));
        JTextField amountField = onEventDispatchThread(() -> findTextField(entryView));
        onEventDispatchThread(() -> {
            amountField.setText("12.30");
            return null;
        });

        JPanel pages = new JPanel(new CardLayout());
        pages.add(entryView, "ENTRY");
        pages.add(new JPanel(), "BILLS");
        onEventDispatchThread(() -> {
            CardLayout layout = (CardLayout) pages.getLayout();
            layout.show(pages, "BILLS");
            layout.show(pages, "ENTRY");
            return null;
        });

        assertEquals("12.30", onEventDispatchThread(amountField::getText));
    }

    private static JTextField findTextField(Container container) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTextField field) {
                return field;
            }
            if (component instanceof Container child) {
                try {
                    return findTextField(child);
                } catch (IllegalStateException exception) {
                    continue;
                }
            }
        }
        throw new IllegalStateException("TextField not found");
    }

    private static <T> T onEventDispatchThread(Callable<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(task.call());
                } catch (Throwable throwable) {
                    failure.set(throwable);
                }
            });
        } catch (InterruptedException | InvocationTargetException exception) {
            throw new AssertionError(exception);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
