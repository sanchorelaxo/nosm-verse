package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.render.RichText;

/**
 * The budget a node's text must fit, and the sanitizer that holds it there.
 *
 * <p>The image mode lifts the 67 character media page budget, because the text
 * is drawn into a picture instead of a media page. It never lifts
 * {@link #MAX_CHARS}: a text that long is unusable in the editor and unreadable
 * on a card. Both measures run on the sanitized text, so markup cannot eat the
 * media page budget and what a later reader sees is what was measured.
 */
public final class TextBudget {

    /** The most text a node may hold, in stored characters. */
    public static final int MAX_CHARS = 4000;

    /** The sentence a refused write carries. */
    public static final String MESSAGE_TOO_LONG = "the text is too long";

    private TextBudget() {
    }

    /**
     * The text with everything outside the safe subset removed, or null when the
     * text is null. A null text means "keep what is stored" on a partial update,
     * so it is passed through rather than turned into an empty text.
     */
    public static String safe(String text) {
        return text == null ? null : RichText.sanitize(text);
    }

    /** True when the text is longer than a node may hold. */
    public static boolean overLimit(String text) {
        return text != null && text.length() > MAX_CHARS;
    }

    /**
     * True when the visible text, markup removed, fits the escaped media page
     * budget. The page carries the letters, not the tags, so the tags do not
     * count against the 67.
     */
    public static boolean fits67(String text) {
        return LslUrlEscape.fits67(RichText.plain(text));
    }
}
