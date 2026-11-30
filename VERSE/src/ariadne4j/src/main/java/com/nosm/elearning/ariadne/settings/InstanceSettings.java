package com.nosm.elearning.ariadne.settings;

import java.util.Map;

/**
 * A read-only view over stored settings values. A key that is absent reads as
 * {@code null} from {@link #value(String)}; an empty string is a real value
 * (for example an unset {@code mediaBaseUrl}), never a missing one.
 */
public record InstanceSettings(Map<String, String> values) {

    public String value(String key) {
        return values.get(key);
    }

    public boolean bool(String key) {
        String raw = values.get(key);
        return raw != null && raw.equalsIgnoreCase("TRUE");
    }

    public int intValue(String key, int fallback) {
        String raw = values.get(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
