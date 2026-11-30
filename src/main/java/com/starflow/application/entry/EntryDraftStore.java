package com.starflow.application.entry;

import java.util.Optional;

/**
 * Persistence port for the single unfinished entry draft, separate from the ledger snapshot.
 */
public interface EntryDraftStore {

    /**
     * Reads the saved draft, or an empty Optional when no draft exists.
     */
    Optional<EntryDraft> load();

    void save(EntryDraft draft);

    void clear();
}
