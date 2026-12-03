package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import org.bson.Document;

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
 * The MongoDB {@link MapStore}, selected by {@code ariadne.store=mongo}. It is
 * a faithful port of {@link InMemoryMapStore}: the whole map is held as one
 * document in the {@code ariadne_maps} collection, with Jackson serialising the
 * records into a {@code draft} sub-document and a {@code snapshots} array of
 * published revisions, plus the per-map id counters ({@code nextNodeId},
 * {@code nextLinkId}, {@code nextAssetId}) that make a deleted link or asset id
 * never come back. The single document in {@code ariadne_current} holds the
 * slug of the map the runtime serves.
 *
 * <p>Every read loads the map's document and rebuilds the working state, and
 * every write upserts the whole document, so the stored graph is the source of
 * truth: a create-publish-read really does cross the wire, which is what the
 * {@code MongoMapStoreIT} proves. The contract is byte-identical to the
 * in-memory store, including the typed {@link AuthoringException} statuses
 * (404 unknown slug/revision/node, 409 duplicate slug, 422 invalid transition)
 * and the deep, frozen publish snapshot.
 */
public class MongoMapStore implements MapStore {

    /** The collection holding one document per map. */
    static final String MAPS_COLLECTION = "ariadne_maps";

    /** The collection holding the single current-map document. */
    static final String CURRENT_COLLECTION = "ariadne_current";

    private static final String CURRENT_ID = "current";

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

    private final MongoClient client;
    private final MongoCollection<Document> maps;
    private final MongoCollection<Document> current;
    private final ObjectMapper mapper;

    /**
     * Opens a client against {@code uri}. The database is the path segment of the
     * URI ({@code mongodb://host:port/ariadne}), defaulting to {@code ariadne}
     * when the URI carries no database.
     */
    public MongoMapStore(String uri) {
        ConnectionString cs = new ConnectionString(uri);
        String database = cs.getDatabase();
        if (database == null || database.isEmpty()) {
            database = "ariadne";
        }
        this.client = MongoClients.create(uri);
        this.maps = client.getDatabase(database).getCollection(MAPS_COLLECTION);
        this.current = client.getDatabase(database).getCollection(CURRENT_COLLECTION);
        this.mapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
    }

    @Override
    public Optional<AuthoringMap> map(String slug) {
        State s = load(slug);
        return s == null ? Optional.empty() : Optional.of(s.map);
    }

    @Override
    public List<AuthoringMap> maps() {
        List<AuthoringMap> live = new ArrayList<>();
        for (State s : loadAll()) {
            if (s.map.status() != MapStatus.ARCHIVED) {
                live.add(s.map);
            }
        }
        return live;
    }

    @Override
    public Optional<DraftMap> draft(String slug) {
        State s = load(slug);
        return s == null ? Optional.empty() : Optional.of(toDraft(s));
    }

    @Override
    public AuthoringMap createMap(String name, String summary, String createdBy) {
        String slug = Slug.of(name);
        if (load(slug) != null) {
            throw AuthoringException.conflict("map " + slug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap m = new AuthoringMap(UUID.randomUUID().toString(), slug, name,
                summary, null, MapStatus.DRAFT, 1, false, createdBy, now, now);
        State s = new State();
        s.map = m;
        save(s);
        return m;
    }

    @Override
    public AuthoringMap renameMap(String slug, String name) {
        State s = require(slug);
        AuthoringMap m = s.map;
        AuthoringMap renamed = new AuthoringMap(m.id(), m.slug(), name, m.summary(),
                m.startNodeId(), m.status(), m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        s.map = renamed;
        save(s);
        return renamed;
    }

    @Override
    public AuthoringMap duplicate(String slug, String newName) {
        State source = require(slug);
        String newSlug = Slug.of(newName);
        if (load(newSlug) != null) {
            throw AuthoringException.conflict("map " + newSlug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap copy = new AuthoringMap(UUID.randomUUID().toString(), newSlug,
                newName, source.map.summary(), null, MapStatus.DRAFT, 1, false,
                source.map.createdBy(), now, now);
        State target = new State();
        target.map = copy;
        copyGraph(source, target);
        save(target);
        return target.map;
    }

    @Override
    public AuthoringMap archive(String slug) {
        State s = require(slug);
        AuthoringMap m = s.map;
        if (m.current()) {
            throw AuthoringException.conflict("map " + slug + " is current");
        }
        AuthoringMap archived = new AuthoringMap(m.id(), m.slug(), m.name(),
                m.summary(), m.startNodeId(), MapStatus.ARCHIVED, m.revision(),
                m.current(), m.createdBy(), m.createdAt(), Instant.now());
        s.map = archived;
        save(s);
        return archived;
    }

    @Override
    public Optional<MapNode> node(String slug, int nodeId) {
        State s = load(slug);
        if (s == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(s.nodes.get(nodeId));
    }

    @Override
    public MapNode createNode(String slug, String title, String text, NodeType type, int x, int y) {
        State s = require(slug);
        int id = ++s.nextNodeId;
        MapNode node = new MapNode(id, s.map.id(), title, text, type, x, y, false, 1, Instant.now());
        s.nodes.put(id, node);
        if (type == NodeType.START && s.map.startNodeId() == null) {
            setStartNodeValue(s, id);
        }
        save(s);
        return node;
    }

    @Override
    public MapNode updateNode(String slug, int nodeId, String title, String text,
                              NodeType type, int expectedRevision) {
        State s = require(slug);
        MapNode existing = requireNode(s, nodeId);
        if (expectedRevision < existing.revision()) {
            throw AuthoringException.conflict("the node changed since it was loaded");
        }
        String newTitle = title != null ? title : existing.title();
        String newText = text != null ? text : existing.text();
        NodeType newType = type != null ? type : existing.type();
        if (newType == NodeType.END && Objects.equals(s.map.startNodeId(), nodeId)) {
            throw AuthoringException.unprocessable("the start node cannot be an end node");
        }
        MapNode updated = new MapNode(existing.id(), existing.mapId(), newTitle, newText,
                newType, existing.x(), existing.y(), existing.visitOnce(),
                existing.revision() + 1, Instant.now());
        s.nodes.put(nodeId, updated);
        save(s);
        return updated;
    }

    @Override
    public MapNode moveNode(String slug, int nodeId, int x, int y) {
        State s = require(slug);
        MapNode existing = requireNode(s, nodeId);
        // A drag never bumps the revision: it is a view-only change, so it must
        // not invalidate another author's loaded copy of the node.
        MapNode moved = new MapNode(existing.id(), existing.mapId(), existing.title(),
                existing.text(), existing.type(), x, y, existing.visitOnce(),
                existing.revision(), Instant.now());
        s.nodes.put(nodeId, moved);
        save(s);
        return moved;
    }

    @Override
    public MapNode setVisitOnce(String slug, int nodeId, boolean visitOnce) {
        State s = require(slug);
        MapNode existing = requireNode(s, nodeId);
        MapNode updated = new MapNode(existing.id(), existing.mapId(), existing.title(),
                existing.text(), existing.type(), existing.x(), existing.y(), visitOnce,
                existing.revision() + 1, Instant.now());
        s.nodes.put(nodeId, updated);
        save(s);
        return updated;
    }

    @Override
    public void deleteNode(String slug, int nodeId, boolean confirm) {
        State s = require(slug);
        requireNode(s, nodeId);
        List<Integer> sources = referenceSources(s, nodeId);
        if (!sources.isEmpty() && !confirm) {
            throw AuthoringException.conflict("node " + nodeId
                    + " is the target of links from node " + join(sources));
        }
        if (Objects.equals(s.map.startNodeId(), nodeId) && s.nodes.size() > 1) {
            throw AuthoringException.unprocessable("a new start node must be chosen first");
        }
        s.nodes.remove(nodeId);
        dropLinksAt(s, nodeId);
        if (Objects.equals(s.map.startNodeId(), nodeId)) {
            // The only node left was the start; clearing it leaves the map
            // without an entry point, which is the state a new map starts in.
            setStartNodeValue(s, null);
        }
        save(s);
    }

    @Override
    public AuthoringMap setStartNode(String slug, int nodeId) {
        State s = require(slug);
        requireNode(s, nodeId);
        AuthoringMap updated = setStartNodeValue(s, nodeId);
        save(s);
        return updated;
    }

    @Override
    public MapLink addLink(String slug, int fromNodeId, Integer toNodeId, String label) {
        State s = require(slug);
        MapNode from = requireNode(s, fromNodeId);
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
            if (!s.nodes.containsKey(toNodeId)) {
                throw AuthoringException.unprocessable("the target is not a node in this map");
            }
        }
        int id = ++s.nextLinkId;
        int order = maxOrder(s, fromNodeId) + 1;
        MapLink link = new MapLink(id, s.map.id(), fromNodeId, toNodeId, label, order,
                false, null, 0, false);
        s.links.put(id, link);
        save(s);
        return link;
    }

    @Override
    public List<MapLink> links(String slug, int fromNodeId) {
        State s = require(slug);
        requireNode(s, fromNodeId);
        return outgoingLinks(s, fromNodeId);
    }

    @Override
    public MapLink reorderLinks(String slug, int fromNodeId, List<Integer> idsInOrder) {
        State s = require(slug);
        requireNode(s, fromNodeId);
        List<Integer> currentIds = new ArrayList<>();
        for (MapLink l : outgoingLinks(s, fromNodeId)) {
            currentIds.add(l.id());
        }
        if (idsInOrder == null || !isPermutation(currentIds, idsInOrder)) {
            throw AuthoringException.unprocessable(
                    "the reorder must be a permutation of the node's links");
        }
        MapLink first = null;
        for (int i = 0; i < idsInOrder.size(); i++) {
            MapLink l = s.links.get(idsInOrder.get(i));
            MapLink reordered = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                    l.label(), i + 1, l.hidden(), l.condition(), l.score(), l.recordsAnswer());
            s.links.put(l.id(), reordered);
            if (i == 0) {
                first = reordered;
            }
        }
        save(s);
        return first;
    }

    @Override
    public MapLink setLinkHidden(String slug, int linkId, boolean hidden) {
        State s = require(slug);
        MapLink l = requireLink(s, linkId);
        MapLink updated = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                l.label(), l.order(), hidden, l.condition(), l.score(), l.recordsAnswer());
        s.links.put(linkId, updated);
        save(s);
        return updated;
    }

    @Override
    public void deleteLink(String slug, int linkId) {
        State s = require(slug);
        MapLink removed = requireLink(s, linkId);
        s.links.remove(linkId);
        // Renumber the survivors of the from-node 1..n; each link keeps its id.
        renumberLinks(s, removed.fromNodeId());
        save(s);
    }

    @Override
    public NodeAsset addAsset(String slug, int nodeId, String type, String name,
                              String value, String target, boolean displace) {
        State s = require(slug);
        requireNode(s, nodeId);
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
        if (SCREEN_TYPES.contains(type) && hasScreenMedia(s, nodeId)) {
            throw AuthoringException.unprocessable("only one screen media asset is allowed");
        }
        if (nodeAssets(s, nodeId).size() >= 12) {
            throw AuthoringException.unprocessable("a node may hold at most twelve assets");
        }
        int id = ++s.nextAssetId;
        int order = maxAssetOrder(s, nodeId) + 1;
        NodeAsset asset = new NodeAsset(id, nodeId, type, name, value, storedTarget, order, displace);
        s.assets.put(id, asset);
        save(s);
        return asset;
    }

    @Override
    public List<NodeAsset> assets(String slug, int nodeId) {
        State s = require(slug);
        requireNode(s, nodeId);
        return nodeAssets(s, nodeId);
    }

    @Override
    public NodeAsset reorderAssets(String slug, int nodeId, List<Integer> idsInOrder) {
        State s = require(slug);
        requireNode(s, nodeId);
        List<Integer> currentIds = new ArrayList<>();
        for (NodeAsset a : nodeAssets(s, nodeId)) {
            currentIds.add(a.id());
        }
        if (idsInOrder == null || !isPermutation(currentIds, idsInOrder)) {
            throw AuthoringException.unprocessable(
                    "the reorder must be a permutation of the node's assets");
        }
        NodeAsset first = null;
        for (int i = 0; i < idsInOrder.size(); i++) {
            NodeAsset a = s.assets.get(idsInOrder.get(i));
            NodeAsset reordered = new NodeAsset(a.id(), a.nodeId(), a.type(), a.name(),
                    a.value(), a.target(), i + 1, a.displace());
            s.assets.put(a.id(), reordered);
            if (i == 0) {
                first = reordered;
            }
        }
        save(s);
        return first;
    }

    @Override
    public void removeAsset(String slug, int nodeId, int assetId) {
        State s = require(slug);
        requireNode(s, nodeId);
        NodeAsset a = s.assets.get(assetId);
        if (a == null || a.nodeId() != nodeId) {
            throw AuthoringException.notFound("asset not found: " + assetId);
        }
        s.assets.remove(assetId);
        // Renumber the survivors 1..n so the authored order stays contiguous.
        List<NodeAsset> survivors = nodeAssets(s, nodeId);
        for (int i = 0; i < survivors.size(); i++) {
            NodeAsset survivor = survivors.get(i);
            s.assets.put(survivor.id(), new NodeAsset(survivor.id(), survivor.nodeId(),
                    survivor.type(), survivor.name(), survivor.value(),
                    survivor.target(), i + 1, survivor.displace()));
        }
        save(s);
    }

    @Override
    public Counter createCounter(String slug, String name, int startValue, boolean visible, int outOf) {
        State s = require(slug);
        if (s.counters.containsKey(name)) {
            throw AuthoringException.conflict("counter " + name + " already exists");
        }
        Counter counter = new Counter(s.map.id(), name, startValue, visible, outOf);
        s.counters.put(name, counter);
        save(s);
        return counter;
    }

    @Override
    public List<Counter> counters(String slug) {
        State s = require(slug);
        return new ArrayList<>(s.counters.values());
    }

    @Override
    public NodeCounterEffect setNodeEffect(String slug, int nodeId, String counter, int delta) {
        State s = require(slug);
        requireNode(s, nodeId);
        requireCounter(s, counter);
        NodeCounterEffect effect = new NodeCounterEffect(nodeId, counter, delta);
        s.effects.computeIfAbsent(nodeId, k -> new LinkedHashMap<>()).put(counter, effect);
        save(s);
        return effect;
    }

    @Override
    public MapLink setLinkCondition(String slug, int linkId, String counter, ConditionOp op, int value) {
        State s = require(slug);
        requireCounter(s, counter);
        MapLink l = requireLink(s, linkId);
        MapLink updated = new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
                l.label(), l.order(), l.hidden(), new Condition(counter, op, value),
                l.score(), l.recordsAnswer());
        s.links.put(linkId, updated);
        save(s);
        return updated;
    }

    @Override
    public List<NodeCounterEffect> effects(String slug, int nodeId) {
        State s = require(slug);
        requireNode(s, nodeId);
        LinkedHashMap<String, NodeCounterEffect> byNode = s.effects.get(nodeId);
        return byNode == null ? new ArrayList<>() : new ArrayList<>(byNode.values());
    }

    @Override
    public AuthoringMap publish(String slug) {
        State s = require(slug);
        DraftMap draft = toDraft(s);
        int revision = s.map.revision() + 1;
        AuthoringMap m = s.map;
        AuthoringMap published = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.PUBLISHED, revision, m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        // The draft's collections are freshly built lists and maps, and every
        // record inside is immutable, so this is a deep, frozen copy: a later
        // edit replaces entries in the live maps and never touches this one.
        DraftMap snapshot = new DraftMap(published, draft.nodes(), draft.links(),
                draft.assets(), draft.counters(), draft.effects());
        s.snapshots.put(revision, snapshot);
        s.map = published;
        save(s);
        return published;
    }

    @Override
    public List<Integer> revisions(String slug) {
        State s = require(slug);
        List<Integer> out = new ArrayList<>(s.snapshots.keySet());
        out.sort(Comparator.naturalOrder());
        return out;
    }

    @Override
    public Optional<DraftMap> published(String slug, Integer revision) {
        if (revision == null) {
            return Optional.empty();
        }
        State s = load(slug);
        if (s == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(s.snapshots.get(revision));
    }

    @Override
    public AuthoringMap rollback(String slug, int revision) {
        State s = require(slug);
        if (!s.snapshots.containsKey(revision)) {
            throw AuthoringException.notFound("revision not found: " + revision);
        }
        AuthoringMap m = s.map;
        AuthoringMap rolled = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.PUBLISHED, revision, m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        s.map = rolled;
        save(s);
        return rolled;
    }

    @Override
    public AuthoringMap unpublish(String slug) {
        State s = require(slug);
        AuthoringMap m = s.map;
        AuthoringMap draft = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                m.startNodeId(), MapStatus.DRAFT, m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        s.map = draft;
        save(s);
        return draft;
    }

    @Override
    public AuthoringMap setCurrent(String slug) {
        State target = require(slug);
        if (target.map.status() != MapStatus.PUBLISHED) {
            throw AuthoringException.unprocessable("map " + slug + " is not published");
        }
        AuthoringMap chosen = null;
        for (State each : loadAll()) {
            AuthoringMap m = each.map;
            boolean isCurrent = m.slug().equals(slug);
            if (m.current() != isCurrent) {
                each.map = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                        m.startNodeId(), m.status(), m.revision(), isCurrent,
                        m.createdBy(), m.createdAt(), Instant.now());
                save(each);
            }
            if (isCurrent) {
                chosen = each.map;
            }
        }
        current.replaceOne(Filters.eq("_id", CURRENT_ID),
                new Document("_id", CURRENT_ID).append("slug", slug),
                new ReplaceOptions().upsert(true));
        return chosen;
    }

    @Override
    public Optional<String> currentSlug() {
        Document doc = current.find(Filters.eq("_id", CURRENT_ID)).first();
        if (doc == null) {
            return Optional.empty();
        }
        String slug = doc.getString("slug");
        if (slug == null) {
            return Optional.empty();
        }
        State s = load(slug);
        if (s != null && s.map.current() && s.map.status() == MapStatus.PUBLISHED) {
            return Optional.of(slug);
        }
        return Optional.empty();
    }

    // ---------------------------------------------------------------------
    // The working state, rebuilt from the stored document on every read.
    // ---------------------------------------------------------------------

    /** One map's full state: the shell, its graph, its snapshots and id counters. */
    private static final class State {
        AuthoringMap map;
        LinkedHashMap<Integer, MapNode> nodes = new LinkedHashMap<>();
        LinkedHashMap<Integer, MapLink> links = new LinkedHashMap<>();
        LinkedHashMap<Integer, NodeAsset> assets = new LinkedHashMap<>();
        LinkedHashMap<String, Counter> counters = new LinkedHashMap<>();
        LinkedHashMap<Integer, LinkedHashMap<String, NodeCounterEffect>> effects = new LinkedHashMap<>();
        LinkedHashMap<Integer, DraftMap> snapshots = new LinkedHashMap<>();
        int nextNodeId;
        int nextLinkId;
        int nextAssetId;
    }

    private State require(String slug) {
        State s = load(slug);
        if (s == null) {
            throw AuthoringException.notFound("map not found: " + slug);
        }
        return s;
    }

    private State load(String slug) {
        Document doc = maps.find(Filters.eq("_id", slug)).first();
        return doc == null ? null : fromDocument(doc);
    }

    private List<State> loadAll() {
        List<State> states = new ArrayList<>();
        for (Document doc : maps.find()) {
            states.add(fromDocument(doc));
        }
        states.sort(Comparator.comparing(s -> s.map.createdAt()));
        return states;
    }

    private void save(State s) {
        Document doc = new Document("_id", s.map.slug());
        doc.put("slug", s.map.slug());
        doc.put("draft", toDocument(toDraft(s)));
        List<Document> snapshots = new ArrayList<>();
        for (Integer revision : sortedRevisions(s)) {
            snapshots.add(toDocument(s.snapshots.get(revision)));
        }
        doc.put("snapshots", snapshots);
        doc.put("nextNodeId", s.nextNodeId);
        doc.put("nextLinkId", s.nextLinkId);
        doc.put("nextAssetId", s.nextAssetId);
        maps.replaceOne(Filters.eq("_id", s.map.slug()), doc, new ReplaceOptions().upsert(true));
    }

    private List<Integer> sortedRevisions(State s) {
        List<Integer> revisions = new ArrayList<>(s.snapshots.keySet());
        revisions.sort(Comparator.naturalOrder());
        return revisions;
    }

    private DraftMap toDraft(State s) {
        List<MapNode> nodeList = new ArrayList<>(s.nodes.values());
        List<MapLink> linkList = new ArrayList<>(s.links.values());
        Map<Integer, List<NodeAsset>> assetMap = new LinkedHashMap<>();
        for (NodeAsset a : s.assets.values()) {
            assetMap.computeIfAbsent(a.nodeId(), k -> new ArrayList<>()).add(a);
        }
        List<Counter> counterList = new ArrayList<>(s.counters.values());
        Map<Integer, List<NodeCounterEffect>> effectMap = new LinkedHashMap<>();
        for (Map.Entry<Integer, LinkedHashMap<String, NodeCounterEffect>> byNode : s.effects.entrySet()) {
            effectMap.put(byNode.getKey(), new ArrayList<>(byNode.getValue().values()));
        }
        return new DraftMap(s.map, nodeList, linkList, assetMap, counterList, effectMap);
    }

    private Document toDocument(DraftMap draft) {
        return Document.parse(writeJson(draft));
    }

    private State fromDocument(Document doc) {
        State s = new State();
        DraftMap draft = readDraft(doc.get("draft"));
        s.map = draft.map();
        for (MapNode n : draft.nodes()) {
            s.nodes.put(n.id(), n);
        }
        for (MapLink l : draft.links()) {
            s.links.put(l.id(), l);
        }
        for (Map.Entry<Integer, List<NodeAsset>> entry : draft.assets().entrySet()) {
            for (NodeAsset a : entry.getValue()) {
                s.assets.put(a.id(), a);
            }
        }
        for (Counter c : draft.counters()) {
            s.counters.put(c.name(), c);
        }
        for (Map.Entry<Integer, List<NodeCounterEffect>> entry : draft.effects().entrySet()) {
            LinkedHashMap<String, NodeCounterEffect> byNode = new LinkedHashMap<>();
            for (NodeCounterEffect e : entry.getValue()) {
                byNode.put(e.counter(), e);
            }
            s.effects.put(entry.getKey(), byNode);
        }
        Object snapshots = doc.get("snapshots");
        if (snapshots instanceof List<?> list) {
            for (Object stored : list) {
                DraftMap snapshot = readDraft(stored);
                s.snapshots.put(snapshot.map().revision(), snapshot);
            }
        }
        s.nextNodeId = intOr(doc.get("nextNodeId"), maxNodeId(s));
        s.nextLinkId = intOr(doc.get("nextLinkId"), maxLinkId(s));
        s.nextAssetId = intOr(doc.get("nextAssetId"), maxAssetId(s));
        return s;
    }

    private DraftMap readDraft(Object stored) {
        if (stored == null) {
            return null;
        }
        String json = stored instanceof Document document ? document.toJson() : stored.toString();
        try {
            return mapper.readValue(json, DraftMap.class);
        } catch (Exception e) {
            throw new IllegalStateException("cannot read a stored map document", e);
        }
    }

    private String writeJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("cannot write a map document", e);
        }
    }

    private static int intOr(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static int maxNodeId(State s) {
        int max = 0;
        for (MapNode n : s.nodes.values()) {
            if (n.id() > max) {
                max = n.id();
            }
        }
        return max;
    }

    private static int maxLinkId(State s) {
        int max = 0;
        for (MapLink l : s.links.values()) {
            if (l.id() > max) {
                max = l.id();
            }
        }
        return max;
    }

    private static int maxAssetId(State s) {
        int max = 0;
        for (NodeAsset a : s.assets.values()) {
            if (a.id() > max) {
                max = a.id();
            }
        }
        return max;
    }

    // ---------------------------------------------------------------------
    // The shared algorithms, ported one-for-one from InMemoryMapStore.
    // ---------------------------------------------------------------------

    private AuthoringMap setStartNodeValue(State s, Integer nodeId) {
        AuthoringMap m = s.map;
        AuthoringMap updated = new AuthoringMap(m.id(), m.slug(), m.name(), m.summary(),
                nodeId, m.status(), m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        s.map = updated;
        return updated;
    }

    private Counter requireCounter(State s, String name) {
        Counter c = s.counters.get(name);
        if (c == null) {
            throw AuthoringException.unprocessable("unknown counter " + name);
        }
        return c;
    }

    private MapNode requireNode(State s, int nodeId) {
        MapNode n = s.nodes.get(nodeId);
        if (n == null) {
            throw AuthoringException.notFound("node not found: " + nodeId);
        }
        return n;
    }

    private MapLink requireLink(State s, int linkId) {
        MapLink l = s.links.get(linkId);
        if (l == null) {
            throw AuthoringException.notFound("link not found: " + linkId);
        }
        return l;
    }

    private int maxOrder(State s, int fromNodeId) {
        int max = 0;
        for (MapLink l : s.links.values()) {
            if (l.fromNodeId() == fromNodeId && l.order() > max) {
                max = l.order();
            }
        }
        return max;
    }

    private int maxAssetOrder(State s, int nodeId) {
        int max = 0;
        for (NodeAsset a : s.assets.values()) {
            if (a.nodeId() == nodeId && a.order() > max) {
                max = a.order();
            }
        }
        return max;
    }

    private List<MapLink> outgoingLinks(State s, int fromNodeId) {
        List<MapLink> out = new ArrayList<>();
        for (MapLink l : s.links.values()) {
            if (l.fromNodeId() == fromNodeId) {
                out.add(l);
            }
        }
        out.sort(Comparator.comparingInt(MapLink::order));
        return out;
    }

    private List<NodeAsset> nodeAssets(State s, int nodeId) {
        List<NodeAsset> out = new ArrayList<>();
        for (NodeAsset a : s.assets.values()) {
            if (a.nodeId() == nodeId) {
                out.add(a);
            }
        }
        out.sort(Comparator.comparingInt(NodeAsset::order));
        return out;
    }

    private boolean hasScreenMedia(State s, int nodeId) {
        for (NodeAsset a : s.assets.values()) {
            if (a.nodeId() == nodeId && SCREEN_TYPES.contains(a.type())) {
                return true;
            }
        }
        return false;
    }

    private boolean isPermutation(List<Integer> current, List<Integer> given) {
        if (current.size() != given.size()) {
            return false;
        }
        Set<Integer> wanted = new HashSet<>(current);
        Set<Integer> proposed = new HashSet<>(given);
        return proposed.size() == given.size() && wanted.equals(proposed);
    }

    private List<Integer> referenceSources(State s, int nodeId) {
        List<Integer> sources = new ArrayList<>();
        for (MapLink l : s.links.values()) {
            Integer to = l.toNodeId();
            if (to != null && to == nodeId && !sources.contains(l.fromNodeId())) {
                sources.add(l.fromNodeId());
            }
        }
        return sources;
    }

    private void dropLinksAt(State s, int nodeId) {
        Set<Integer> affectedFrom = new HashSet<>();
        for (MapLink l : s.links.values()) {
            if (l.fromNodeId() != nodeId && l.toNodeId() != null && l.toNodeId() == nodeId) {
                affectedFrom.add(l.fromNodeId());
            }
        }
        s.links.values().removeIf(l -> l.fromNodeId() == nodeId
                || (l.toNodeId() != null && l.toNodeId() == nodeId));
        // A dropped incoming link leaves a gap in its source's outgoing order;
        // renumber each source that survived the delete 1..n.
        for (int from : affectedFrom) {
            if (s.nodes.containsKey(from)) {
                renumberLinks(s, from);
            }
        }
    }

    /** Renumbers the survivor links of {@code fromNodeId} to 1..n, keeping each id. */
    private void renumberLinks(State s, int fromNodeId) {
        List<MapLink> survivors = outgoingLinks(s, fromNodeId);
        for (int i = 0; i < survivors.size(); i++) {
            MapLink l = survivors.get(i);
            if (l.order() != i + 1) {
                s.links.put(l.id(), new MapLink(l.id(), l.mapId(), l.fromNodeId(), l.toNodeId(),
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

    /**
     * Copies the source state's nodes, links and assets onto the fresh
     * {@code target}. Node ids are renumbered 1..n in the source's insertion
     * order; links and assets get fresh per-map ids and their endpoints remapped
     * to the new node ids. The start node is remapped too, and the source is left
     * untouched.
     */
    private void copyGraph(State source, State target) {
        Map<Integer, Integer> nodeIdMap = new LinkedHashMap<>();
        int nodeId = 0;
        for (MapNode n : source.nodes.values()) {
            int fresh = ++nodeId;
            target.nodes.put(fresh, new MapNode(fresh, target.map.id(), n.title(), n.text(),
                    n.type(), n.x(), n.y(), n.visitOnce(), n.revision(), n.updatedAt()));
            nodeIdMap.put(n.id(), fresh);
        }
        target.nextNodeId = nodeId;
        Integer remappedStart = source.map.startNodeId() == null ? null
                : nodeIdMap.get(source.map.startNodeId());
        if (remappedStart != null) {
            target.map = new AuthoringMap(target.map.id(), target.map.slug(), target.map.name(),
                    target.map.summary(), remappedStart, target.map.status(), target.map.revision(),
                    target.map.current(), target.map.createdBy(), target.map.createdAt(),
                    target.map.updatedAt());
        }

        int linkId = 0;
        for (MapLink l : source.links.values()) {
            int fresh = ++linkId;
            Integer to = l.toNodeId() == null ? null : nodeIdMap.get(l.toNodeId());
            target.links.put(fresh, new MapLink(fresh, target.map.id(),
                    nodeIdMap.get(l.fromNodeId()), to, l.label(), l.order(), l.hidden(),
                    l.condition(), l.score(), l.recordsAnswer()));
        }
        target.nextLinkId = linkId;

        int assetId = 0;
        for (NodeAsset a : source.assets.values()) {
            Integer mappedNode = nodeIdMap.get(a.nodeId());
            if (mappedNode == null) {
                continue;
            }
            int fresh = ++assetId;
            target.assets.put(fresh, new NodeAsset(fresh, mappedNode, a.type(),
                    a.name(), a.value(), a.target(), a.order(), a.displace()));
        }
        target.nextAssetId = assetId;

        // Counters copy by name so a link condition (copied verbatim above) still
        // resolves against the copy; the counter carries the fresh map id. Node
        // effects copy onto the fresh node ids the copy just minted, so they too
        // point at counters the copy defines.
        for (Counter c : source.counters.values()) {
            target.counters.put(c.name(), new Counter(target.map.id(), c.name(),
                    c.startValue(), c.visible(), c.outOf()));
        }
        for (Map.Entry<Integer, LinkedHashMap<String, NodeCounterEffect>> byNode : source.effects.entrySet()) {
            Integer mappedNode = nodeIdMap.get(byNode.getKey());
            if (mappedNode == null) {
                continue;
            }
            LinkedHashMap<String, NodeCounterEffect> copied = new LinkedHashMap<>();
            for (NodeCounterEffect e : byNode.getValue().values()) {
                copied.put(e.counter(), new NodeCounterEffect(mappedNode, e.counter(), e.delta()));
            }
            target.effects.put(mappedNode, copied);
        }
    }
}
