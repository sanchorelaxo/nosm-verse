package com.nosm.elearning.ariadne.authoring;

import java.time.Instant;

/**
 * The shell of an authoring map: its identity, its stable slug, the lifecycle
 * status and revision, and the timestamps. Nodes, links and assets hang off it
 * in later tasks.
 *
 * <p>{@code startNodeId} is null until the map is given an entry node, and
 * {@code current} marks the one published revision that in-world clients serve.
 */
public record AuthoringMap(String id, String slug, String name, String summary,
                           Integer startNodeId, MapStatus status, int revision,
                           boolean current, String createdBy,
                           Instant createdAt, Instant updatedAt) {
}
