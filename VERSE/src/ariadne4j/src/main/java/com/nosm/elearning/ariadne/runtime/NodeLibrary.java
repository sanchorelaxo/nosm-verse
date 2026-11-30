package com.nosm.elearning.ariadne.runtime;

import java.util.Optional;

/**
 * The read side of published maps. A JSON-file adapter ships in slice 1; a
 * Mongo/published-revision adapter can replace it in slice 2 without touching
 * the writer or the controllers.
 */
public interface NodeLibrary {

    Optional<NodeView> publishedNode(String mapSlug, int nodeId);

    Optional<String> currentMapSlug();

    boolean hasMap(String mapSlug);
}
