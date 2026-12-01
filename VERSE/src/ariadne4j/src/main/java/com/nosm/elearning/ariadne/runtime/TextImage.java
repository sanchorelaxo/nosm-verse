package com.nosm.elearning.ariadne.runtime;

/**
 * The text-image a node carries on its XML: the {@code src} the in-world
 * controller resolves against the media base url, and the number of
 * {@code seconds} the image stays on screen. An absent image is
 * {@link #none()}, which makes the writer omit the element entirely.
 */
public record TextImage(String src, int seconds) {

    private static final TextImage NONE = new TextImage("", 0);

    public static TextImage none() {
        return NONE;
    }

    public boolean present() {
        return src != null && !src.isBlank();
    }
}
