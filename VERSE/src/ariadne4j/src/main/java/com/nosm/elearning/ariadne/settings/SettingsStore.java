package com.nosm.elearning.ariadne.settings;

/**
 * The only way anything reads or writes instance settings. Consumers inject this
 * and call {@link #load()} per request, so a write is visible to every reader at
 * once rather than at the next restart.
 */
public interface SettingsStore {

    InstanceSettings load();

    void save(InstanceSettings settings);
}
