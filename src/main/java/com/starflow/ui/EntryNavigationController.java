package com.starflow.ui;

import java.util.Objects;
import java.util.function.IntSupplier;

import com.starflow.ui.entry.EntryView;

/** Decides how a pending entry draft must be handled before leaving its page. */
final class EntryNavigationController {
    enum LeaveDecision {
        PROCEED,
        SAVE,
        DISCARD,
        CANCEL,
        BUSY,
        CLEANUP_REQUIRED
    }

    private final EntryView entryView;
    private final IntSupplier draftAction;

    EntryNavigationController(EntryView entryView, IntSupplier draftAction) {
        this.entryView = Objects.requireNonNull(entryView, "entryView");
        this.draftAction = Objects.requireNonNull(draftAction, "draftAction");
    }

    LeaveDecision requestLeave() {
        if (entryView.isBusy()) {
            return LeaveDecision.BUSY;
        }
        if (entryView.hasUnresolvedDraftCleanup()) {
            return LeaveDecision.CLEANUP_REQUIRED;
        }
        if (!entryView.hasPendingDraft()) {
            return LeaveDecision.PROCEED;
        }
        return switch (draftAction.getAsInt()) {
            case 0 -> LeaveDecision.SAVE;
            case 1 -> LeaveDecision.DISCARD;
            default -> LeaveDecision.CANCEL;
        };
    }
}
