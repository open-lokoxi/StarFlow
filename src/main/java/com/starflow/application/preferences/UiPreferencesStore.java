package com.starflow.application.preferences;

import com.starflow.application.result.Result;

public interface UiPreferencesStore {
    UiPreferences load();

    Result<Void> save(UiPreferences preferences);
}
