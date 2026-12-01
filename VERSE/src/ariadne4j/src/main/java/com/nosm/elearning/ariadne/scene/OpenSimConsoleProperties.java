package com.nosm.elearning.ariadne.scene;

/**
 * Normalized connection settings for the headless OpenSimulator REST console.
 *
 * <p>The compact constructor applies the same normalization the Spring
 * {@code @Value} defaults would: a blank {@code baseUrl} falls back to the
 * local console endpoint, a single trailing slash is stripped, and null
 * credentials become the empty string so callers never have to null-check.</p>
 */
public record OpenSimConsoleProperties(String baseUrl, String user, String pass) {

    private static final String DEFAULT_BASE_URL = "http://127.0.0.1:9000";

    public OpenSimConsoleProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = DEFAULT_BASE_URL;
        }
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        user = user == null ? "" : user;
        pass = pass == null ? "" : pass;
    }
}
