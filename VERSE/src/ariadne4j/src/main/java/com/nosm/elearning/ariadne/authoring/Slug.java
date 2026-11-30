package com.nosm.elearning.ariadne.authoring;

import java.util.Locale;

/**
 * Turns an author-supplied name into a URL- and display-safe slug: lowercase,
 * hyphen-separated, ASCII. A pure function: no Spring, no I/O.
 *
 * <p>Every character outside {@code [a-z0-9]} becomes a hyphen, runs of hyphens
 * collapse to one, and leading and trailing hyphens are trimmed, so a non-ASCII
 * letter (for example {@code é}) is dropped through its separator.
 */
public final class Slug {

    private Slug() {
    }

    public static String of(String name) {
        if (name == null) {
            return "";
        }
        String collapsed = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+", "")
                .replaceAll("-+$", "");
        return collapsed;
    }
}
