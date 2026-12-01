package com.nosm.elearning.ariadne.authoring;

/**
 * A named counter on an authoring map: the value a node effect moves and a link
 * condition tests. The {@code name} is unique inside the map, {@code startValue}
 * is the value a fresh play-through begins with, {@code visible} marks whether
 * the value is shown to the learner, and {@code outOf} is the target the counter
 * counts toward.
 */
public record Counter(String mapId, String name, int startValue, boolean visible, int outOf) {
}
