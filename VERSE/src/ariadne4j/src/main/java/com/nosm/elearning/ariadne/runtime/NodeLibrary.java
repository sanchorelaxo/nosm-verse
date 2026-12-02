package com.nosm.elearning.ariadne.runtime;

import java.util.List;
import java.util.Optional;

/**
 * The read side of published maps. A JSON-file adapter ships in slice 1; a
 * Mongo/published-revision adapter can replace it in slice 2 without touching
 * the writer or the controllers.
 *
 * <p>Contract for adapters: {@link #hasMap(String)} plus {@link #publishedNode}
 * answer "map not found" (404) separately from "node not found", so a caller may
 * make two lookups. The slice-1 adapter re-reads the file for each, which is
 * cheap; a slice-2 adapter should do both in one round trip. An adapter must
 * also handle a {@code current} slug that does not resolve to a map, which the
 * legacy route treats as "map not found".
 */
public interface NodeLibrary {

    Optional<NodeView> publishedNode(String mapSlug, int nodeId);

    Optional<String> currentMapSlug();

    boolean hasMap(String mapSlug);

    List<PublishedMap> publishedMaps();
}
