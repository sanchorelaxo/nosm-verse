package com.nosm.elearning.ariadne.authoring;

/**
 * One counter effect a node applies when it is visited: {@code counter} moves by
 * {@code delta}. The counter is named, not referenced by id, and is resolved
 * against the map's counters; a node holds at most one effect per counter.
 */
public record NodeCounterEffect(int nodeId, String counter, int delta) {
}
