package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.render.TextImageService;
import com.nosm.elearning.ariadne.runtime.AriadneAsset;
import com.nosm.elearning.ariadne.runtime.CounterView;
import com.nosm.elearning.ariadne.runtime.NodeLibrary;
import com.nosm.elearning.ariadne.runtime.NodeView;
import com.nosm.elearning.ariadne.runtime.OptionLink;
import com.nosm.elearning.ariadne.runtime.PublishedMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The runtime read side over the authoring store: it serves the map the
 * authoring API published, from that map's pinned published revision.
 *
 * <p>It implements the slice-1 {@link NodeLibrary} port unchanged, so it can
 * stand in as the runtime bean without touching the writer or the controllers.
 * The port method {@link #publishedNode(String, int)} answers with no session:
 * link conditions test the counters' start values and no effect is applied. The
 * session-aware overload {@link #publishedNode(String, int, String)} takes the
 * per-session {@link SessionCounters} the in-world controller keeps, so link
 * conditions are evaluated against the session's live values, a link whose
 * condition is false is dropped before numbering, and a node's effects apply
 * once per session on first visit.
 */
public class AriadneNodeLibrary implements NodeLibrary {

    private final MapStore store;
    private final SessionCounters sessions;
    private final TextImageService images;

    public AriadneNodeLibrary(MapStore store) {
        this(store, new SessionCounters());
    }

    public AriadneNodeLibrary(MapStore store, SessionCounters sessions) {
        this(store, sessions, TextImageService.disabled());
    }

    /**
     * The library over {@code images}: a served node carries the static-store
     * url of the card rendered for its published revision, or none when that
     * revision was published with the image mode off.
     */
    public AriadneNodeLibrary(MapStore store, SessionCounters sessions, TextImageService images) {
        this.store = store;
        this.sessions = sessions;
        this.images = images;
    }

    @Override
    public Optional<NodeView> publishedNode(String mapSlug, int nodeId) {
        return publishedNode(mapSlug, nodeId, null);
    }

    /**
     * Serves {@code nodeId} from the map's pinned published revision, evaluated
     * against the session's counters. A {@code null} session is the stateless
     * read the slice-1 port promises: conditions test the counters' start values
     * and no effect is applied.
     */
    public Optional<NodeView> publishedNode(String mapSlug, int nodeId, String sessionId) {
        AuthoringMap map = store.map(mapSlug).orElse(null);
        if (map == null || map.status() != MapStatus.PUBLISHED) {
            return Optional.empty();
        }
        DraftMap snapshot = store.published(mapSlug, map.revision()).orElse(null);
        if (snapshot == null) {
            return Optional.empty();
        }
        MapNode node = findNode(snapshot.nodes(), nodeId);
        if (node == null) {
            return Optional.empty();
        }
        List<Counter> counters = snapshot.counters();

        // Options first, evaluated against the session's counters as they stand
        // on arrival: a link whose condition is false is dropped before
        // numbering, so the survivors number 1..n with no gap.
        List<OptionLink> links = new ArrayList<>();
        for (MapLink link : orderedLinks(snapshot.links(), nodeId)) {
            if (link.hidden()) {
                continue;
            }
            if (!conditionHolds(link.condition(), counters, mapSlug, sessionId)) {
                continue;
            }
            int ref = link.toNodeId() == null ? 0 : link.toNodeId();
            links.add(new OptionLink(link.id(), ref, link.label()));
        }

        // The node's effects land once per session, on the first visit.
        if (sessionId != null && sessions.markVisitedOnce(sessionId, mapSlug, nodeId)) {
            for (NodeCounterEffect effect : orderedEffects(snapshot.effects(), nodeId)) {
                int start = startValue(counters, effect.counter());
                int current = sessions.value(sessionId, mapSlug, effect.counter(), start);
                sessions.set(sessionId, mapSlug, effect.counter(), current + effect.delta());
            }
        }

        // Only visible counters ride on the node.
        List<CounterView> counterViews = new ArrayList<>();
        for (Counter counter : counters) {
            if (!counter.visible()) {
                continue;
            }
            int value = counter.startValue();
            if (sessionId != null) {
                value = sessions.value(sessionId, mapSlug, counter.name(), counter.startValue());
            }
            counterViews.add(new CounterView(counter.name(), value, counter.outOf()));
        }

        List<AriadneAsset> assets = new ArrayList<>();
        for (NodeAsset asset : orderedAssets(snapshot.assets(), nodeId)) {
            assets.add(new AriadneAsset(asset.id(), asset.type(), asset.name(),
                    asset.value(), asset.target(), asset.displace()));
        }

        boolean terminal = node.type() == NodeType.END;
        String textImageUrl = images.url(mapSlug, nodeId, map.revision());
        return Optional.of(new NodeView(node.id(), node.title(), node.title(), node.text(),
                terminal, links, assets, counterViews,
                textImageUrl.isEmpty() ? null : textImageUrl));
    }

    @Override
    public Optional<String> currentMapSlug() {
        return store.currentSlug();
    }

    @Override
    public boolean hasMap(String mapSlug) {
        return store.map(mapSlug).isPresent();
    }

    @Override
    public List<PublishedMap> publishedMaps() {
        Comparator<AuthoringMap> byName = Comparator
                .comparing((AuthoringMap map) -> map.name().toLowerCase())
                .thenComparing(AuthoringMap::slug);
        return store.maps().stream()
                .filter(map -> map.status() == MapStatus.PUBLISHED)
                .sorted(byName)
                .map(map -> new PublishedMap(map.slug(), map.name()))
                .toList();
    }

    private boolean conditionHolds(Condition condition, List<Counter> counters,
                                   String mapSlug, String sessionId) {
        if (condition == null) {
            return true;
        }
        int start = startValue(counters, condition.counter());
        int value = sessionId == null ? start
                : sessions.value(sessionId, mapSlug, condition.counter(), start);
        return compare(value, condition.op(), condition.value());
    }

    private static boolean compare(int value, ConditionOp op, int expected) {
        switch (op) {
            case EQ:
                return value == expected;
            case NE:
                return value != expected;
            case LT:
                return value < expected;
            case LTE:
                return value <= expected;
            case GT:
                return value > expected;
            case GTE:
                return value >= expected;
            default:
                return false;
        }
    }

    private static int startValue(List<Counter> counters, String name) {
        for (Counter counter : counters) {
            if (counter.name().equals(name)) {
                return counter.startValue();
            }
        }
        return 0;
    }

    private static MapNode findNode(List<MapNode> nodes, int nodeId) {
        for (MapNode node : nodes) {
            if (node.id() == nodeId) {
                return node;
            }
        }
        return null;
    }

    private static List<MapLink> orderedLinks(List<MapLink> links, int fromNodeId) {
        List<MapLink> out = new ArrayList<>();
        for (MapLink link : links) {
            if (link.fromNodeId() == fromNodeId) {
                out.add(link);
            }
        }
        out.sort(Comparator.comparingInt(MapLink::order));
        return out;
    }

    private static List<NodeAsset> orderedAssets(java.util.Map<Integer, List<NodeAsset>> assets, int nodeId) {
        List<NodeAsset> out = assets.get(nodeId);
        if (out == null) {
            return List.of();
        }
        List<NodeAsset> sorted = new ArrayList<>(out);
        sorted.sort(Comparator.comparingInt(NodeAsset::order));
        return sorted;
    }

    private static List<NodeCounterEffect> orderedEffects(
            java.util.Map<Integer, List<NodeCounterEffect>> effects, int nodeId) {
        List<NodeCounterEffect> out = effects.get(nodeId);
        return out == null ? List.of() : out;
    }
}
