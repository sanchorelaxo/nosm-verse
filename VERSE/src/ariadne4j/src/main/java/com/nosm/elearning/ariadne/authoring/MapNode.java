package com.nosm.elearning.ariadne.authoring;

import java.time.Instant;

/**
 * One decision point in a map: the text the player sees, where it sits on the
 * authoring canvas, whether a session may visit it only once, and the revision a
 * concurrent save compares against.
 *
 * <p>{@code revision} is bumped on every field change except a move, so a drag
 * on the canvas never invalidates another author's loaded copy; {@code visitOnce}
 * and everything else a save touches does bump it. Node ids are integers unique
 * inside their map and start at 1.
 */
public record MapNode(int id, String mapId, String title, String text, NodeType type,
                      int x, int y, boolean visitOnce, int revision, Instant updatedAt) {
}
