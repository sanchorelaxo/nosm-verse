package com.nosm.elearning.ariadne.authoring;

import java.nio.charset.StandardCharsets;

/**
 * A mirror of Second Life's {@code llEscapeURL}, used to enforce the 67
 * character in-world media page budget. A pure function: no Spring, no I/O.
 *
 * <p>Only the unreserved characters {@code A-Z a-z 0-9 - _ . ~} pass through
 * unescaped; every other byte of the UTF-8 encoding is emitted as {@code %}
 * followed by two uppercase hex digits.
 */
public final class LslUrlEscape {

    private static final int LIMIT = 67;

    private LslUrlEscape() {
    }

    public static String escaped(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%');
                out.append(Character.toUpperCase(Character.forDigit((c >> 4) & 0xF, 16)));
                out.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return out.toString();
    }

    public static int escapedLength(String s) {
        return escaped(s).length();
    }

    public static boolean fits67(String s) {
        return escapedLength(s) <= LIMIT;
    }
}
