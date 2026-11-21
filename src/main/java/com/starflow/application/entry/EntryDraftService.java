package com.starflow.application.entry;

import java.util.Objects;
import java.util.Optional;

/** Application use case for loading, explicitly saving, or deleting the one entry draft. */
public final class EntryDraftService {
    private final EntryDraftStore store;

    public EntryDraftService(EntryDraftStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    public Optional<EntryDraft> load() {
        return store.load();
    }

    public void save(EntryDraft draft) {
        store.save(Objects.requireNonNull(draft, "draft"));
    }

    public void clear() {
        store.clear();
    }
}
