package com.nosm.elearning.ariadne.authoring;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The in-memory per-session counter state the runtime read consults. One map per
 * session, one value per counter name, both created on first use. The class also
 * remembers which {@code (session, map, node)} triples have been visited, so a
 * node's effects are applied once per session on the first visit and never again.
 *
 * <p>Nothing here is persisted; a session is ephemeral by design, so a restart
 * starts every session at the counters' start values. The store is a
 * {@link ConcurrentHashMap}, so concurrent reads of different sessions never
 * interfere.
 */
public class SessionCounters {

    /** sessionId -> mapSlug -> counter name -> value. */
    private final Map<String, Map<String, Map<String, Integer>>> values = new ConcurrentHashMap<>();

    /** The visited {@code session:map:node} keys, one per node a session entered. */
    private final Set<String> visited = ConcurrentHashMap.newKeySet();

    /** The session's value for {@code name}, or {@code defaultValue} when unset. */
    public int value(String sessionId, String mapSlug, String name, int defaultValue) {
        Integer stored = forMap(sessionId, mapSlug).get(name);
        return stored == null ? defaultValue : stored;
    }

    /** Sets the session's value for {@code name}. */
    public void set(String sessionId, String mapSlug, String name, int value) {
        forMap(sessionId, mapSlug).put(name, value);
    }

    /**
     * Records that a session has entered a node, returning {@code true} only the
     * first time. A {@code true} answer is the caller's cue to apply the node's
     * effects; a {@code false} means the node was visited before, so the effects
     * must not be applied again.
     */
    public boolean markVisitedOnce(String sessionId, String mapSlug, int nodeId) {
        return visited.add(sessionId + ":" + mapSlug + ":" + nodeId);
    }

    private Map<String, Integer> forMap(String sessionId, String mapSlug) {
        return values.computeIfAbsent(sessionId, k -> new ConcurrentHashMap<>())
                     .computeIfAbsent(mapSlug, k -> new ConcurrentHashMap<>());
    }
}
