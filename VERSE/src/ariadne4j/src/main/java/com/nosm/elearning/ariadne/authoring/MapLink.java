package com.nosm.elearning.ariadne.authoring;

/**
 * One ordered traversal link out of a node: the option an author writes, its
 * target node and the position it holds on the media page.
 *
 * <p>{@code id} is unique inside the map and is never reused, even after a
 * delete. {@code order} is the stored authoring position and only ever grows on
 * add; the display {@code number} is not stored, it is the 1-based rank of the
 * link among the node's visible links sorted by {@code order}, assigned at
 * render time so a reorder or a delete renumbers the survivors 1..n with no gap.
 * {@code hidden} takes a link out of the offered options without losing its slot;
 * {@code condition}, {@code score} and {@code recordsAnswer} are filled in by
 * task 7.
 */
public record MapLink(int id, String mapId, int fromNodeId, Integer toNodeId,
                      String label, int order, boolean hidden, Condition condition,
                      int score, boolean recordsAnswer) {
}
