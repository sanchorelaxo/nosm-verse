package com.nosm.elearning.ariadne.settings;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Validation for the keys slice 1 owns. A pure function: no Spring, no I/O.
 * Each refusal is one complete sentence the settings page can show and the HTTP
 * layer can return unchanged. Keys the rules do not own pass through untouched.
 */
public final class SettingsRules {

    private static final String MODE = "textImageMode must be off, auto or always";
    private static final String WIDTH = "textImageWidth must be 512, 1024 or 2048";
    private static final String SCALE = "textImageScale must be small, medium or large";
    private static final String SECONDS = "textImageSeconds must be between 3 and 30";
    private static final String ABSOLUTE = "mediaBaseUrl must be an absolute http or https URL";
    private static final String NO_SLASH = "mediaBaseUrl must not end with a slash";
    private static final String OAR_CAP = "oarMaxMb must be between 1 and 10240";
    private static final String IAR_CAP = "iarMaxMb must be between 1 and 10240";

    private SettingsRules() {
    }

    public static Optional<String> errorFor(String key, String value) {
        switch (key) {
            case "textImageMode":
                return member(value, List.of("off", "auto", "always"), MODE);
            case "textImageWidth":
                return member(value, List.of("512", "1024", "2048"), WIDTH);
            case "textImageScale":
                return member(value, List.of("small", "medium", "large"), SCALE);
            case "textImageSeconds":
                return seconds(value);
            case "mediaBaseUrl":
                return mediaBaseUrl(value);
            case "oarMaxMb":
                return bounded(value, 1, 10240, OAR_CAP);
            case "iarMaxMb":
                return bounded(value, 1, 10240, IAR_CAP);
            case "assetsDir":
                return assetsDir(value);
            default:
                return Optional.empty();
        }
    }

    /**
     * The asset corpus folder: blank keeps the server default, otherwise it must
     * be an absolute path with no {@code ..} segment, so a typo cannot walk the
     * library out of the operator's chosen tree.
     */
    private static Optional<String> assetsDir(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String trimmed = value.trim();
        if (!Path.of(trimmed).isAbsolute()) {
            return Optional.of("assetsDir must be an absolute folder path");
        }
        for (String segment : trimmed.split("/")) {
            if (segment.equals("..")) {
                return Optional.of("assetsDir must not contain ..");
            }
        }
        return Optional.empty();
    }

    private static Optional<String> member(String value, List<String> allowed, String error) {
        if (value != null && allowed.contains(value)) {
            return Optional.empty();
        }
        return Optional.of(error);
    }

    private static Optional<String> seconds(String value) {
        if (value != null) {
            try {
                int parsed = Integer.parseInt(value.trim());
                if (parsed >= 3 && parsed <= 30) {
                    return Optional.empty();
                }
            } catch (NumberFormatException ignored) {
                // falls through to the refusal below
            }
        }
        return Optional.of(SECONDS);
    }

    private static Optional<String> bounded(String value, int low, int high, String error) {
        if (value != null) {
            try {
                int parsed = Integer.parseInt(value.trim());
                if (parsed >= low && parsed <= high) {
                    return Optional.empty();
                }
            } catch (NumberFormatException ignored) {
                // falls through to the refusal below
            }
        }
        return Optional.of(error);
    }

    private static Optional<String> mediaBaseUrl(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            return Optional.of(ABSOLUTE);
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        boolean httpish = scheme != null
                && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"));
        if (!httpish || host == null || host.isEmpty()) {
            return Optional.of(ABSOLUTE);
        }
        if (value.endsWith("/")) {
            return Optional.of(NO_SLASH);
        }
        // java.net.URI.getHost() returns the bracketed form "[::1]" for an IPv6
        // literal, so strip the brackets before the loopback check.
        String bare = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1) : host;
        if (bare.equals("127.0.0.1") || bare.equalsIgnoreCase("localhost")
                || bare.equals("::1") || bare.equals("0.0.0.0")) {
            return Optional.of("the player cannot reach " + bare);
        }
        return Optional.empty();
    }
}
