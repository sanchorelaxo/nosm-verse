package com.nosm.elearning.ariadne.render;

/**
 * One styled run of node text, produced by {@link RichText#parse(String)} and
 * consumed by the card renderer. Runs are emitted at every formatting, colour
 * or line boundary, so each run is drawn with a single font and paint.
 *
 * <p>{@code color} is a 24-bit {@code 0xRRGGBB} value, or {@code 0} for the
 * default colour. {@code lineBreak} is true when this run starts a new line
 * (after a break, paragraph or list item). {@code bullet} is the prefix the
 * renderer draws inline for a list item ({@code "1. "}, {@code "2. "}, or
 * {@code "\u2022 "}), or {@code null} for ordinary text.
 */
public record Inline(String text, boolean bold, boolean italic, boolean underline,
                     int color, boolean lineBreak, String bullet) {

    public Inline {
        text = text == null ? "" : text;
    }

    public boolean isList() {
        return bullet != null;
    }
}
