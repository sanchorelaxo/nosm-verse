package com.nosm.elearning.ariadne.authoring;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The in-memory {@link MapStore}: a single {@link LinkedHashMap} keyed by slug
 * so insertion order is stable. It is the only implementation tests use, so no
 * test needs MongoDB.
 *
 * <p>The maps, their nodes and the node id counters live here; links and assets
 * arrive in later tasks. A per-map node id is the next integer for that map
 * (starting at 1), so a second map's first node is also 1.
 */
public class InMemoryMapStore implements MapStore {

    private final Map<String, AuthoringMap> bySlug = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Integer, MapNode>> nodesByMap = new LinkedHashMap<>();
    private final Map<String, Integer> nextNodeId = new LinkedHashMap<>();

    // Links arrive in task 5; until the link routes exist this records the
    // from/to pairs the node delete guard needs, keyed by map slug.
    private final Map<String, List<int[]>> linksByMap = new LinkedHashMap<>();

    /**
     * Records that {@code fromNodeId} has a link to {@code toNodeId} in the map
     * {@code slug}. A temporary bridge until task 5's {@code addLink} lands; the
     * node delete guard reads it to name the sources of a blocking reference.
     */
    void addLinkReference(String slug, int fromNodeId, int toNodeId) {
        linksByMap.computeIfAbsent(slug, k -> new ArrayList<>()).add(new int[]{fromNodeId, toNodeId});
    }

    @Override
    public Optional<AuthoringMap> map(String slug) {
        return Optional.ofNullable(bySlug.get(slug));
    }

    @Override
    public List<AuthoringMap> maps() {
        List<AuthoringMap> live = new ArrayList<>();
        for (AuthoringMap m : bySlug.values()) {
            if (m.status() != MapStatus.ARCHIVED) {
                live.add(m);
            }
        }
        return live;
    }

    @Override
    public AuthoringMap createMap(String name, String summary, String createdBy) {
        String slug = Slug.of(name);
        if (bySlug.containsKey(slug)) {
            throw AuthoringException.conflict("map " + slug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap m = new AuthoringMap(UUID.randomUUID().toString(), slug, name,
                summary, null, MapStatus.DRAFT, 1, false, createdBy, now, now);
        bySlug.put(slug, m);
        return m;
    }

    @Override
    public AuthoringMap renameMap(String slug, String name) {
        AuthoringMap m = require(slug);
        AuthoringMap renamed = new AuthoringMap(m.id(), m.slug(), name, m.summary(),
                m.startNodeId(), m.status(), m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        bySlug.put(slug, renamed);
        return renamed;
    }

    @Override
    public AuthoringMap duplicate(String slug, String newName) {
        AuthoringMap source = require(slug);
        String newSlug = Slug.of(newName);
        if (bySlug.containsKey(newSlug)) {
            throw AuthoringException.conflict("map " + newSlug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap copy = new AuthoringMap(UUID.randomUUID().toString(), newSlug,
                newName, source.summary(), null, MapStatus.DRAFT, 1, false,
                source.createdBy(), now, now);
        bySlug.put(newSlug, copy);
        return copy;
    }

    @Override
    public AuthoringMap archive(String slug) {
        AuthoringMap m = require(slug);
        if (m.current()) {
            throw AuthoringException.conflict("map " + slug + " is current");
        }
        AuthoringMap archived = new AuthoringMap(m.id(), m.slug(), m.name(),
                m.summary(), m.startNodeId(), MapStatus.ARCHIVED, m.revision(),
                m.current(), m.createdBy(), m.createdAt(), Instant.now());
        bySlug.put(slug, archived);
        return archived;
    }

    @Override
    public Optional<MapNode> node(String slug, int nodeId) {
        LinkedHashMap<Integer, MapNode> nodes = nodesByMap.get(slug);
        return nodes == null ? Optional.empty() : Optional.ofNullable(nodes.get(nodeId));
    }

    @Override
    public MapNode createNode(String slug, String title, String text, NodeType type, int x, int y) {
        AuthoringMap m = require(slug);
        int id = nextNodeId.merge(slug, 1, Integer::sum);
        MapNode node = new MapNode(id, m.id(), title, text, type, x, y, false, 1, Instant.now());
        nodes(slug).put(id, node);
        if (type == NodeType.START && m.startNodeId() == null) {
            setStartNode(slug, id);
        }
        return node;
    }

    @Override
    public MapNode updateNode(String slug, int nodeId, String title, String text,
                              NodeType type, int expectedRevision) {
        AuthoringMap m = require(slug);
        MapNode existing = requireNode(slug, nodeId);
        if (expectedRevision < existing.revision()) {
            throw AuthoringException.conflict("the node changed since it was loaded");
        }
        String newTitle = title != null ? title : existing.title();
        String newText = text != null ? text : existing.text();
        NodeType newType = type != null ? type : existing.type();
        if (newType == NodeType.END && Objects.equals(m.startNodeId(), nodeId)) {
            throw AuthoringException.unprocessable("the start node cannot be an end node");
        }
        MapNode updated = new MapNode(existing.id(), existing.mapId(), newTitle, newText,
                newType, existing.x(), existing.y(), existing.visitOnce(),
                existing.revision() + 1, Instant.now());
        nodes(slug).put(nodeId, updated);
        return updated;
    }

    @Override
    public MapNode moveNode(String slug, int nodeId, int x, int y) {
        require(slug);
        MapNode existing = requireNode(slug, nodeId);
        // A drag never bumps the revision: it is a view-only change, so it must
        // not invalidate another author's loaded copy of the node.
        MapNode moved = new MapNode(existing.id(), existing.mapId(), existing.title(),
                existing.text(), existing.type(), x, y, existing.visitOnce(),
                existing.revision(), Instant.now());
        nodes(slug).put(nodeId, moved);
        return moved;
    }

    @Override
    public MapNode setVisitOnce(String slug, int nodeId, boolean visitOnce) {
        require(slug);
        MapNode existing = requireNode(slug, nodeId);
        MapNode updated = new MapNode(existing.id(), existing.mapId(), existing.title(),
                existing.text(), existing.type(), existing.x(), existing.y(), visitOnce,
                existing.revision() + 1, Instant.now());
        nodes(slug).put(nodeId, updated);
        return updated;
    }

    @Override
    public void deleteNode(String slug, int nodeId, boolean confirm) {
        AuthoringMap m = require(slug);
        requireNode(slug, nodeId);
        List<Integer> sources = referenceSources(slug, nodeId);
        if (!sources.isEmpty() && !confirm) {
            throw AuthoringException.conflict("node " + nodeId
                    + " is the target of links from node " + join(sources));
        }
        LinkedHashMap<Integer, MapNode> nodes = nodes(slug);
        if (Objects.equals(m.startNodeId(), nodeId) && nodes.size() > 1) {
            throw AuthoringException.unprocessable("a new start node must be chosen first");
        }
        nodes.remove(nodeId);
        dropReferencesTo(slug, nodeId);
        if (Objects.equals(m.startNodeId(), nodeId)) {
            // The only node left was the start; clearing it leaves the map
            // without an entry point, which is the state a new map starts in.
            setStartNodeValue(slug, m, null);
        }
    }

    @Override
    public AuthoringMap setStartNode(String slug, int nodeId) {
        AuthoringMap m = require(slug);
        requireNode(slug, nodeId);
        return setStartNodeValue(slug, m, nodeId);
    }

    private AuthoringMap setStartNodeValue(String slug, AuthoringMap m, Integer nodeId) {
        AuthoringMap updated = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                nodeId, m.status(), m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        bySlug.put(slug, updated);
        return updated;
    }

    private LinkedHashMap<Integer, MapNode> nodes(String slug) {
        return nodesByMap.computeIfAbsent(slug, k -> new LinkedHashMap<>());
    }

    private MapNode requireNode(String slug, int nodeId) {
        MapNode n = nodes(slug).get(nodeId);
        if (n == null) {
            throw AuthoringException.notFound("node not found: " + nodeId);
        }
        return n;
    }

    private List<Integer> referenceSources(String slug, int nodeId) {
        List<Integer> sources = new ArrayList<>();
        for (int[] ref : linksByMap.getOrDefault(slug, List.of())) {
            if (ref[1] == nodeId) {
                sources.add(ref[0]);
            }
        }
        return sources;
    }

    private void dropReferencesTo(String slug, int nodeId) {
        List<int[]> refs = linksByMap.get(slug);
        if (refs != null) {
            refs.removeIf(ref -> ref[1] == nodeId);
        }
    }

    private String join(List<Integer> ids) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(ids.get(i));
        }
        return out.toString();
    }

    private AuthoringMap require(String slug) {
        AuthoringMap m = bySlug.get(slug);
        if (m == null) {
            throw AuthoringException.notFound("map not found: " + slug);
        }
        return m;
    }
}
