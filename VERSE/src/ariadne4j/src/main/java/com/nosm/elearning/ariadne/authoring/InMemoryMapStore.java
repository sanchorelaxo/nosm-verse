package com.nosm.elearning.ariadne.authoring;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The in-memory {@link MapStore}: a single {@link LinkedHashMap} keyed by slug
 * so insertion order is stable. It is the only implementation tests use, so no
 * test needs MongoDB.
 *
 * <p>The maps, their nodes, their links, their assets and the per-map id
 * counters live here. A per-map node id is the next integer for that
 * map (starting at 1), so a second map's first node is also 1. Link and asset
 * ids follow the same shape but are never reused: the counter only increases.
 */
public class InMemoryMapStore implements MapStore {

    /** The eighth asset type: a region snapshot whose value names an OAR file. */
    private static final String SCENE_TYPE = "Scene";

    /** The ninth asset type: an inventory archive whose value names an IAR file. */
    private static final String BUNDLE_TYPE = "Bundle";

    /** Every asset type an author may write, in the order the error lists them. */
    private static final List<String> ASSET_TYPES = List.of("SLAnimation", "SLSound",
            "SLObject", "SLNotecard", "VPDText", "VPDImage", "VPDMedia", SCENE_TYPE,
            BUNDLE_TYPE);

    /** The VPD kinds, which need no target; everything else is an SL kind. */
    private static final Set<String> VPD_TYPES = Set.of("VPDText", "VPDImage", "VPDMedia");

    /** The two VPD kinds that drive the shared screen and are mutually exclusive. */
    private static final Set<String> SCREEN_TYPES = Set.of("VPDImage", "VPDMedia");

    private final Map<String, AuthoringMap> bySlug = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Integer, MapNode>> nodesByMap = new LinkedHashMap<>();
    private final Map<String, Integer> nextNodeId = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Integer, MapLink>> linksByMap = new LinkedHashMap<>();
    private final Map<String, Integer> nextLinkId = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Integer, NodeAsset>> assetsByMap = new LinkedHashMap<>();
    private final Map<String, Integer> nextAssetId = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<String, Counter>> countersByMap = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>>> effectsByMap =
            new LinkedHashMap<>();
    // The immutable published snapshots, per map keyed by revision. A snapshot
    // is a frozen copy of the draft at publish time; later edits to the live
    // graph never reach it.
    private final Map<String, LinkedHashMap<Integer, DraftMap>> snapshots = new LinkedHashMap<>();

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
    public Optional<DraftMap> draft(String slug) {
        AuthoringMap m = bySlug.get(slug);
        if (m == null) {
            return Optional.empty();
        }
        List<MapNode> nodeList = new ArrayList<>(nodes(slug).values());
        List<MapLink> linkList = new ArrayList<>(linksById(slug).values());
        Map<Integer, List<NodeAsset>> assetMap = new LinkedHashMap<>();
        for (NodeAsset a : assetsById(slug).values()) {
            assetMap.computeIfAbsent(a.nodeId(), k -> new ArrayList<>()).add(a);
        }
        List<Counter> counterList = new ArrayList<>(counterMap(slug).values());
        Map<Integer, List<NodeCounterEffect>> effectMap = new LinkedHashMap<>();
        LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> effects = effectsByMap.get(slug);
        if (effects != null) {
            for (Map.Entry<Integer, LinkedHashMap<String, NodeCounterEffect>> byNode
                    : effects.entrySet()) {
                effectMap.put(byNode.getKey(), new ArrayList<>(byNode.getValue().values()));
            }
        }
        return Optional.of(new DraftMap(m, nodeList, linkList, assetMap, counterList, effectMap));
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
        // Deep-copy the graph so a copy is self-contained: nodes, links and
        // assets all get fresh per-map ids that collide with neither the source
        // nor each other, and the source is left untouched.
        copyGraph(slug, newSlug, source, copy);
        return bySlug.get(newSlug);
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
        dropLinksAt(slug, nodeId);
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

    @Override
    public MapLink addLink(String slug, int fromNodeId, Integer toNodeId, String label) {
        AuthoringMap m = require(slug);
        MapNode from = requireNode(slug, fromNodeId);
        if (from.type() == NodeType.END) {
            throw AuthoringException.unprocessable("an end node has no options");
        }
        if (label == null || label.isEmpty()) {
            throw AuthoringException.unprocessable("the link label is required");
        }
        if (label.length() > 60) {
            throw AuthoringException.unprocessable("the label may not exceed 60 characters");
        }
        if (toNodeId != null) {
            if (toNodeId == fromNodeId) {
                throw AuthoringException.unprocessable("a link cannot point at its own node");
            }
            if (node(slug, toNodeId).isEmpty()) {
                throw AuthoringException.unprocessable("the target is not a node in this map");
            }
        }
        int id = nextLinkId.merge(slug, 1, Integer::sum);
        int order = maxOrder(slug, fromNodeId) + 1;
        MapLink link = new MapLink(id, m.id(), fromNodeId, toNodeId, label, order,
                false, null, 0, false);
        linksById(slug).put(id, link);
        return link;
    }

    @Override
    public List<MapLink> links(String slug, int fromNodeId) {
        require(slug);
        requireNode(slug, fromNodeId);
        List<MapLink> out = new ArrayList<>();
        for (MapLink l : linksById(slug).values()) {
            if (l.fromNodeId() == fromNodeId) {
                out.add(l);
            }
        }
        out.sort(Comparator.comparingInt(MapLink::order));
        return out;
    }

    @Override
    public MapLink reorderLinks(String slug, int fromNodeId, List<Integer> idsInOrder) {
        require(slug);
        requireNode(slug, fromNodeId);
        List<Integer> currentIds = new ArrayList<>();
        for (MapLink l : links(slug, fromNodeId)) {
            currentIds.add(l.id());
        }
        if (idsInOrder == null || !isPermutation(currentIds, idsInOrder)) {
            throw AuthoringException.unprocessable(
                    "the reorder must be a permutation of the node's links");
        }
        LinkedHashMap<Integer, MapLink> all = linksById(slug);
        MapLink first = null;
        for (int i = 0; i < idsInOrder.size(); i++) {
            MapLink l = all.get(idsInOrder.get(i));
            MapLink reordered = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                    l.label(), i + 1, l.hidden(), l.condition(), l.score(), l.recordsAnswer());
            all.put(l.id(), reordered);
            if (i == 0) {
                first = reordered;
            }
        }
        return first;
    }

    @Override
    public MapLink setLinkHidden(String slug, int linkId, boolean hidden) {
        require(slug);
        MapLink l = requireLink(slug, linkId);
        MapLink updated = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                l.label(), l.order(), hidden, l.condition(), l.score(), l.recordsAnswer());
        linksById(slug).put(linkId, updated);
        return updated;
    }

    @Override
    public void deleteLink(String slug, int linkId) {
        require(slug);
        MapLink removed = requireLink(slug, linkId);
        linksById(slug).remove(linkId);
        // Renumber the survivors of the from-node 1..n; each link keeps its id.
        renumberLinks(slug, removed.fromNodeId());
    }

    @Override
    public NodeAsset addAsset(String slug, int nodeId, String type, String name,
                              String value, String target, boolean displace) {
        require(slug);
        requireNode(slug, nodeId);
        if (type == null || !ASSET_TYPES.contains(type)) {
            throw AuthoringException.unprocessable("unknown asset type " + type
                    + "; valid types are " + String.join(", ", ASSET_TYPES));
        }
        if (value == null || value.isEmpty()) {
            throw AuthoringException.unprocessable("the asset value is required");
        }
        if (value.length() > 1024) {
            throw AuthoringException.unprocessable("the asset value may not exceed 1024 characters");
        }
        if (name != null && name.length() > 64) {
            throw AuthoringException.unprocessable("the asset name may not exceed 64 characters");
        }
        String storedTarget = target;
        if (VPD_TYPES.contains(type) || SCENE_TYPE.equals(type) || BUNDLE_TYPE.equals(type)) {
            // A VPD asset drives the page itself and needs no in-world object;
            // a scene loads on the region, so it needs none either.
            storedTarget = null;
        } else if (target == null || target.isEmpty()) {
            throw AuthoringException.unprocessable("an SL asset needs a target");
        }
        if (SCREEN_TYPES.contains(type) && hasScreenMedia(slug, nodeId)) {
            throw AuthoringException.unprocessable("only one screen media asset is allowed");
        }
        if (assets(slug, nodeId).size() >= 12) {
            throw AuthoringException.unprocessable("a node may hold at most twelve assets");
        }
        int id = nextAssetId.merge(slug, 1, Integer::sum);
        int order = maxAssetOrder(slug, nodeId) + 1;
        NodeAsset asset = new NodeAsset(id, nodeId, type, name, value, storedTarget, order, displace);
        assetsById(slug).put(id, asset);
        return asset;
    }

    @Override
    public List<NodeAsset> assets(String slug, int nodeId) {
        require(slug);
        requireNode(slug, nodeId);
        List<NodeAsset> out = new ArrayList<>();
        for (NodeAsset a : assetsById(slug).values()) {
            if (a.nodeId() == nodeId) {
                out.add(a);
            }
        }
        out.sort(Comparator.comparingInt(NodeAsset::order));
        return out;
    }

    @Override
    public NodeAsset reorderAssets(String slug, int nodeId, List<Integer> idsInOrder) {
        require(slug);
        requireNode(slug, nodeId);
        List<Integer> currentIds = new ArrayList<>();
        for (NodeAsset a : assets(slug, nodeId)) {
            currentIds.add(a.id());
        }
        if (idsInOrder == null || !isPermutation(currentIds, idsInOrder)) {
            throw AuthoringException.unprocessable(
                    "the reorder must be a permutation of the node's assets");
        }
        LinkedHashMap<Integer, NodeAsset> all = assetsById(slug);
        NodeAsset first = null;
        for (int i = 0; i < idsInOrder.size(); i++) {
            NodeAsset a = all.get(idsInOrder.get(i));
            NodeAsset reordered = new NodeAsset(a.id(), a.nodeId(), a.type(), a.name(),
                    a.value(), a.target(), i + 1, a.displace());
            all.put(a.id(), reordered);
            if (i == 0) {
                first = reordered;
            }
        }
        return first;
    }

    @Override
    public void removeAsset(String slug, int nodeId, int assetId) {
        require(slug);
        requireNode(slug, nodeId);
        NodeAsset a = assetsById(slug).get(assetId);
        if (a == null || a.nodeId() != nodeId) {
            throw AuthoringException.notFound("asset not found: " + assetId);
        }
        assetsById(slug).remove(assetId);
        // Renumber the survivors 1..n so the authored order stays contiguous.
        LinkedHashMap<Integer, NodeAsset> all = assetsById(slug);
        List<NodeAsset> survivors = assets(slug, nodeId);
        for (int i = 0; i < survivors.size(); i++) {
            NodeAsset s = survivors.get(i);
            all.put(s.id(), new NodeAsset(s.id(), s.nodeId(), s.type(), s.name(),
                    s.value(), s.target(), i + 1, s.displace()));
        }
    }

    @Override
    public Counter createCounter(String slug, String name, int startValue, boolean visible, int outOf) {
        AuthoringMap m = require(slug);
        LinkedHashMap<String, Counter> existing = counterMap(slug);
        if (existing.containsKey(name)) {
            throw AuthoringException.conflict("counter " + name + " already exists");
        }
        Counter counter = new Counter(m.id(), name, startValue, visible, outOf);
        existing.put(name, counter);
        return counter;
    }

    @Override
    public List<Counter> counters(String slug) {
        require(slug);
        return new ArrayList<>(counterMap(slug).values());
    }

    @Override
    public NodeCounterEffect setNodeEffect(String slug, int nodeId, String counter, int delta) {
        require(slug);
        requireNode(slug, nodeId);
        requireCounter(slug, counter);
        NodeCounterEffect effect = new NodeCounterEffect(nodeId, counter, delta);
        effectsById(slug).computeIfAbsent(nodeId, k -> new LinkedHashMap<>()).put(counter, effect);
        return effect;
    }

    @Override
    public MapLink setLinkCondition(String slug, int linkId, String counter, ConditionOp op, int value) {
        require(slug);
        requireCounter(slug, counter);
        MapLink l = requireLink(slug, linkId);
        MapLink updated = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                l.label(), l.order(), l.hidden(), new Condition(counter, op, value),
                l.score(), l.recordsAnswer());
        linksById(slug).put(linkId, updated);
        return updated;
    }

    @Override
    public List<NodeCounterEffect> effects(String slug, int nodeId) {
        require(slug);
        requireNode(slug, nodeId);
        LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> all = effectsByMap.get(slug);
        if (all == null) {
            return new ArrayList<>();
        }
        LinkedHashMap<String, NodeCounterEffect> byNode = all.get(nodeId);
        return byNode == null ? new ArrayList<>() : new ArrayList<>(byNode.values());
    }

    @Override
    public AuthoringMap publish(String slug) {
        AuthoringMap m = require(slug);
        DraftMap draft = draft(slug)
                .orElseThrow(() -> AuthoringException.notFound("map not found: " + slug));
        int revision = m.revision() + 1;
        AuthoringMap published = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.PUBLISHED, revision, m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        // The draft's collections are freshly built lists and maps, and every
        // record inside is immutable, so this is a deep, frozen copy: a later
        // edit replaces entries in the live maps and never touches this one.
        DraftMap snapshot = new DraftMap(published, draft.nodes(), draft.links(),
                draft.assets(), draft.counters(), draft.effects());
        snapshots.computeIfAbsent(slug, k -> new LinkedHashMap<>()).put(revision, snapshot);
        bySlug.put(slug, published);
        return published;
    }

    @Override
    public List<Integer> revisions(String slug) {
        require(slug);
        LinkedHashMap<Integer, DraftMap> byRevision = snapshots.get(slug);
        if (byRevision == null) {
            return new ArrayList<>();
        }
        List<Integer> out = new ArrayList<>(byRevision.keySet());
        out.sort(Comparator.naturalOrder());
        return out;
    }

    @Override
    public Optional<DraftMap> published(String slug, Integer revision) {
        if (revision == null) {
            return Optional.empty();
        }
        LinkedHashMap<Integer, DraftMap> byRevision = snapshots.get(slug);
        if (byRevision == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byRevision.get(revision));
    }

    @Override
    public AuthoringMap rollback(String slug, int revision) {
        AuthoringMap m = require(slug);
        LinkedHashMap<Integer, DraftMap> byRevision = snapshots.get(slug);
        if (byRevision == null || !byRevision.containsKey(revision)) {
            throw AuthoringException.notFound("revision not found: " + revision);
        }
        AuthoringMap rolled = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.PUBLISHED, revision, m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        bySlug.put(slug, rolled);
        return rolled;
    }

    @Override
    public AuthoringMap unpublish(String slug) {
        AuthoringMap m = require(slug);
        AuthoringMap draft = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.DRAFT, m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        bySlug.put(slug, draft);
        return draft;
    }

    @Override
    public AuthoringMap setCurrent(String slug) {
        AuthoringMap m = require(slug);
        if (m.status() != MapStatus.PUBLISHED) {
            throw AuthoringException.unprocessable("map " + slug + " is not published");
        }
        AuthoringMap chosen = null;
        for (Map.Entry<String, AuthoringMap> entry : bySlug.entrySet()) {
            AuthoringMap current = entry.getValue();
            boolean isCurrent = entry.getKey().equals(slug);
            if (current.current() != isCurrent) {
                entry.setValue(new AuthoringMap(current.id(), current.slug(), current.name(),
                        current.summary(), current.startNodeId(), current.status(),
                        current.revision(), isCurrent, current.createdBy(),
                        current.createdAt(), Instant.now()));
            }
            if (isCurrent) {
                chosen = entry.getValue();
            }
        }
        return chosen;
    }

    @Override
    public Optional<String> currentSlug() {
        for (AuthoringMap m : bySlug.values()) {
            if (m.current() && m.status() == MapStatus.PUBLISHED) {
                return Optional.of(m.slug());
            }
        }
        return Optional.empty();
    }

    private LinkedHashMap<String, Counter> counterMap(String slug) {
        return countersByMap.computeIfAbsent(slug, k -> new LinkedHashMap<>());
    }

    private LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> effectsById(String slug) {
        return effectsByMap.computeIfAbsent(slug, k -> new LinkedHashMap<>());
    }

    /** Resolves a counter by name against the map, refusing one the map does not define. */
    private Counter requireCounter(String slug, String name) {
        Counter c = counterMap(slug).get(name);
        if (c == null) {
            throw AuthoringException.unprocessable("unknown counter " + name);
        }
        return c;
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

    private LinkedHashMap<Integer, MapLink> linksById(String slug) {
        return linksByMap.computeIfAbsent(slug, k -> new LinkedHashMap<>());
    }

    private LinkedHashMap<Integer, NodeAsset> assetsById(String slug) {
        return assetsByMap.computeIfAbsent(slug, k -> new LinkedHashMap<>());
    }

    private int maxAssetOrder(String slug, int nodeId) {
        int max = 0;
        for (NodeAsset a : assetsById(slug).values()) {
            if (a.nodeId() == nodeId && a.order() > max) {
                max = a.order();
            }
        }
        return max;
    }

    /** Whether the node already holds a screen media asset ({@code VPDImage}/{@code VPDMedia}). */
    private boolean hasScreenMedia(String slug, int nodeId) {
        for (NodeAsset a : assetsById(slug).values()) {
            if (a.nodeId() == nodeId && SCREEN_TYPES.contains(a.type())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Copies the source map's nodes, links and assets onto the fresh {@code newSlug}.
     * Node ids are renumbered 1..n in the source's insertion order; links and assets
     * get fresh per-map ids and their endpoints remapped to the new node ids. The
     * start node is remapped too, and the source is left untouched.
     */
    private void copyGraph(String sourceSlug, String newSlug, AuthoringMap source, AuthoringMap copy) {
        Map<Integer, Integer> nodeIdMap = new LinkedHashMap<>();
        LinkedHashMap<Integer, MapNode> sourceNodes = nodesByMap.get(sourceSlug);
        LinkedHashMap<Integer, MapNode> targetNodes = nodes(newSlug);
        int nodeId = 0;
        if (sourceNodes != null) {
            for (MapNode n : sourceNodes.values()) {
                int fresh = ++nodeId;
                targetNodes.put(fresh, new MapNode(fresh, copy.id(), n.title(), n.text(),
                        n.type(), n.x(), n.y(), n.visitOnce(), n.revision(), n.updatedAt()));
                nodeIdMap.put(n.id(), fresh);
            }
        }
        if (nodeId > 0) {
            nextNodeId.put(newSlug, nodeId);
        }
        Integer remappedStart = source.startNodeId() == null ? null : nodeIdMap.get(source.startNodeId());
        if (remappedStart != null) {
            setStartNodeValue(newSlug, bySlug.get(newSlug), remappedStart);
        }

        LinkedHashMap<Integer, MapLink> sourceLinks = linksByMap.get(sourceSlug);
        LinkedHashMap<Integer, MapLink> targetLinks = linksById(newSlug);
        int linkId = 0;
        if (sourceLinks != null) {
            for (MapLink l : sourceLinks.values()) {
                int fresh = ++linkId;
                Integer to = l.toNodeId() == null ? null : nodeIdMap.get(l.toNodeId());
                targetLinks.put(fresh, new MapLink(fresh, copy.id(),
                        nodeIdMap.get(l.fromNodeId()), to, l.label(), l.order(), l.hidden(),
                        l.condition(), l.score(), l.recordsAnswer()));
            }
        }
        if (linkId > 0) {
            nextLinkId.put(newSlug, linkId);
        }

        LinkedHashMap<Integer, NodeAsset> sourceAssets = assetsByMap.get(sourceSlug);
        LinkedHashMap<Integer, NodeAsset> targetAssets = assetsById(newSlug);
        int assetId = 0;
        if (sourceAssets != null) {
            for (NodeAsset a : sourceAssets.values()) {
                Integer mappedNode = nodeIdMap.get(a.nodeId());
                if (mappedNode == null) {
                    continue;
                }
                int fresh = ++assetId;
                targetAssets.put(fresh, new NodeAsset(fresh, mappedNode, a.type(),
                        a.name(), a.value(), a.target(), a.order(), a.displace()));
            }
        }
        if (assetId > 0) {
            nextAssetId.put(newSlug, assetId);
        }

        // Counters copy by name so a link condition (copied verbatim above) still
        // resolves against the copy; the counter carries the fresh map id. Node
        // effects copy onto the fresh node ids the copy just minted, so they too
        // point at counters the copy defines.
        LinkedHashMap<String, Counter> sourceCounters = countersByMap.get(sourceSlug);
        if (sourceCounters != null) {
            LinkedHashMap<String, Counter> targetCounters = counterMap(newSlug);
            for (Counter c : sourceCounters.values()) {
                targetCounters.put(c.name(), new Counter(copy.id(), c.name(),
                        c.startValue(), c.visible(), c.outOf()));
            }
        }

        LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> sourceEffects =
                effectsByMap.get(sourceSlug);
        if (sourceEffects != null) {
            LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> targetEffects =
                    effectsById(newSlug);
            for (Map.Entry<Integer, LinkedHashMap<String, NodeCounterEffect>> byNode
                    : sourceEffects.entrySet()) {
                Integer mappedNode = nodeIdMap.get(byNode.getKey());
                if (mappedNode == null) {
                    continue;
                }
                LinkedHashMap<String, NodeCounterEffect> copied = new LinkedHashMap<>();
                for (NodeCounterEffect e : byNode.getValue().values()) {
                    copied.put(e.counter(), new NodeCounterEffect(mappedNode, e.counter(), e.delta()));
                }
                targetEffects.put(mappedNode, copied);
            }
        }
    }

    private MapNode requireNode(String slug, int nodeId) {
        MapNode n = nodes(slug).get(nodeId);
        if (n == null) {
            throw AuthoringException.notFound("node not found: " + nodeId);
        }
        return n;
    }

    private MapLink requireLink(String slug, int linkId) {
        MapLink l = linksById(slug).get(linkId);
        if (l == null) {
            throw AuthoringException.notFound("link not found: " + linkId);
        }
        return l;
    }

    private int maxOrder(String slug, int fromNodeId) {
        int max = 0;
        for (MapLink l : linksById(slug).values()) {
            if (l.fromNodeId() == fromNodeId && l.order() > max) {
                max = l.order();
            }
        }
        return max;
    }

    private boolean isPermutation(List<Integer> current, List<Integer> given) {
        if (current.size() != given.size()) {
            return false;
        }
        Set<Integer> wanted = new HashSet<>(current);
        Set<Integer> proposed = new HashSet<>(given);
        return proposed.size() == given.size() && wanted.equals(proposed);
    }

    /** The distinct source nodes of the links that target {@code nodeId}. */
    private List<Integer> referenceSources(String slug, int nodeId) {
        List<Integer> sources = new ArrayList<>();
        for (MapLink l : linksById(slug).values()) {
            Integer to = l.toNodeId();
            if (to != null && to == nodeId && !sources.contains(l.fromNodeId())) {
                sources.add(l.fromNodeId());
            }
        }
        return sources;
    }

    /** Drops every link that starts or ends at the deleted {@code nodeId}. */
    private void dropLinksAt(String slug, int nodeId) {
        LinkedHashMap<Integer, MapLink> all = linksById(slug);
        Set<Integer> affectedFrom = new HashSet<>();
        for (MapLink l : all.values()) {
            if (l.fromNodeId() != nodeId && l.toNodeId() != null && l.toNodeId() == nodeId) {
                affectedFrom.add(l.fromNodeId());
            }
        }
        all.values().removeIf(l -> l.fromNodeId() == nodeId
                || (l.toNodeId() != null && l.toNodeId() == nodeId));
        // A dropped incoming link leaves a gap in its source's outgoing order;
        // renumber each source that survived the delete 1..n.
        for (int from : affectedFrom) {
            if (nodes(slug).containsKey(from)) {
                renumberLinks(slug, from);
            }
        }
    }

    /** Renumbers the survivor links of {@code fromNodeId} to 1..n, keeping each id. */
    private void renumberLinks(String slug, int fromNodeId) {
        LinkedHashMap<Integer, MapLink> all = linksById(slug);
        List<MapLink> survivors = links(slug, fromNodeId);
        for (int i = 0; i < survivors.size(); i++) {
            MapLink l = survivors.get(i);
            if (l.order() != i + 1) {
                all.put(l.id(), new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                        l.label(), i + 1, l.hidden(), l.condition(), l.score(), l.recordsAnswer()));
            }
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
