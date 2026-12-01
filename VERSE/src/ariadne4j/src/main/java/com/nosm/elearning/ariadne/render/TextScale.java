package com.nosm.elearning.ariadne.render;

/**
 * Visual size presets for the text card. Each names how much of the text column
 * the body should fill: the renderer grows a short body towards the target and
 * clamps a long one down to fit, so the preset steers the fill instead of
 * pinning a fixed point size.
 */
public enum TextScale {

    SMALL(14, 0.70f),
    MEDIUM(20, 0.85f),
    LARGE(28, 1.00f);

    private final int basePoints;
    private final float fillTarget;

    TextScale(int basePoints, float fillTarget) {
        this.basePoints = basePoints;
        this.fillTarget = fillTarget;
    }

    public int basePoints() {
        return basePoints;
    }

    /** Share of the available body height this preset asks the body to occupy. */
    public float fillTarget() {
        return fillTarget;
    }

    /**
     * The preset named by a settings value, or {@link #MEDIUM} for anything
     * unrecognised (a null, blank or misspelled value still renders).
     */
    public static TextScale of(String value) {
        if (value != null) {
            for (TextScale scale : values()) {
                if (scale.name().equalsIgnoreCase(value.trim())) {
                    return scale;
                }
            }
        }
        return MEDIUM;
    }
}
