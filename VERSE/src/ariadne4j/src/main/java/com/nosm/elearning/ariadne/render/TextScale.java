package com.nosm.elearning.ariadne.render;

/**
 * Visual size presets for the text card. Each is a starting point size for the
 * body text; the renderer clamps downward to fit the card but never grows past
 * the preset, so the choice is a ceiling the user controls.
 */
public enum TextScale {

    SMALL(14),
    MEDIUM(20),
    LARGE(28);

    private final int basePoints;

    TextScale(int basePoints) {
        this.basePoints = basePoints;
    }

    public int basePoints() {
        return basePoints;
    }
}
