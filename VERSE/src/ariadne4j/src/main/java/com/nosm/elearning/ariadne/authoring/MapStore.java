package com.nosm.elearning.ariadne.authoring;

import java.util.List;
import java.util.Optional;

/**
 * The authoring storage port. Implementations hold maps by their stable slug;
 * the in-memory implementation is the only one tests use.
 */
public interface MapStore {

    Optional<AuthoringMap> map(String slug);

    List<AuthoringMap> maps();

    /**
     * The whole of the map as one immutable aggregate: its shell plus every
     * node, link and asset, every counter and every node effect. Empty when no
     * map has that slug. This is the single view the validator and publish read.
     */
    Optional<DraftMap> draft(String slug);

    AuthoringMap createMap(String name, String summary, String createdBy);

    AuthoringMap renameMap(String slug, String name);

    AuthoringMap duplicate(String slug, String newName);

    AuthoringMap archive(String slug);

    Optional<MapNode> node(String slug, int nodeId);

    MapNode createNode(String slug, String title, String text, NodeType type, int x, int y);

    MapNode updateNode(String slug, int nodeId, String title, String text, NodeType type, int expectedRevision);

    MapNode moveNode(String slug, int nodeId, int x, int y);

    MapNode setVisitOnce(String slug, int nodeId, boolean visitOnce);

    void deleteNode(String slug, int nodeId, boolean confirm);

    AuthoringMap setStartNode(String slug, int nodeId);

    /**
     * Adds an ordered traversal link out of {@code fromNodeId}. The id is the
     * map's next link id and only ever increases, so a deleted id is never
     * reused; {@code order} is the node's current maximum order plus one. An
     * end node, an empty or over-long label, a link onto its own node and a
     * target outside the map are all refused.
     */
    MapLink addLink(String slug, int fromNodeId, Integer toNodeId, String label);

    /** The node's outgoing links in authoring order (ascending {@code order}). */
    List<MapLink> links(String slug, int fromNodeId);

    /**
     * Rewrites the node's link orders from {@code idsInOrder} (position i gets
     * order i + 1). The list must be a permutation of the node's link ids.
     * Returns the first link in the new order, or null when the node has none.
     */
    MapLink reorderLinks(String slug, int fromNodeId, List<Integer> idsInOrder);

    /** Sets whether a link is offered, keeping its stored order and id. */
    MapLink setLinkHidden(String slug, int linkId, boolean hidden);

    /** Removes a link. The survivors keep their order and renumber at render. */
    void deleteLink(String slug, int linkId);

    /**
     * Adds an ordered Ariadne asset to {@code nodeId}. The id is the map's next
     * asset id and only ever increases, so a deleted id is never reused; the
     * order is the node's current maximum order plus one. An unknown type, an
     * empty or over-long value, an over-long name, an {@code SL*} type without a
     * target, a second screen media asset and a thirteenth asset are all refused.
     * A {@code VPD*} type is stored with a null target.
     */
    NodeAsset addAsset(String slug, int nodeId, String type, String name, String value, String target, boolean displace);

    /** The node's assets in authoring order (ascending {@code order}). */
    List<NodeAsset> assets(String slug, int nodeId);

    /**
     * Rewrites the node's asset orders from {@code idsInOrder} (position i gets
     * order i + 1). The list must be a permutation of the node's asset ids.
     * Returns the first asset in the new order, or null when the node has none.
     */
    NodeAsset reorderAssets(String slug, int nodeId, List<Integer> idsInOrder);

    /** Removes an asset and renumbers the survivors' order 1..n. */
    void removeAsset(String slug, int nodeId, int assetId);

    /**
     * Names a counter on the map. The name is unique inside the map, so a
     * repeated name is refused; {@code startValue} is the value a fresh
     * play-through begins with, {@code visible} marks whether the value is shown
     * and {@code outOf} is the target it counts toward.
     */
    Counter createCounter(String slug, String name, int startValue, boolean visible, int outOf);

    /** The map's counters in the order they were named. */
    List<Counter> counters(String slug);

    /**
     * Sets the effect {@code nodeId} applies when it is visited: {@code counter}
     * moves by {@code delta}. The counter is resolved against the map's counters,
     * so a name the map does not define is refused. A node holds one effect per
     * counter, so a second set replaces the first.
     */
    NodeCounterEffect setNodeEffect(String slug, int nodeId, String counter, int delta);

    /**
     * Guards a link with a condition: the option is offered only when
     * {@code counter} compares to {@code value} under {@code op}. The counter is
     * resolved against the map's counters, so a name the map does not define is
     * refused.
     */
    MapLink setLinkCondition(String slug, int linkId, String counter, ConditionOp op, int value);

    /** The counter effects {@code nodeId} applies, in the order they were set. */
    List<NodeCounterEffect> effects(String slug, int nodeId);

    /**
     * Publishes the map's current draft. The caller has already run the
     * validator, so this only copies the draft into an immutable snapshot under
     * a fresh revision ({@code revision + 1}), sets {@code status=PUBLISHED} and
     * returns the updated shell. {@code current} is never touched. A snapshot is
     * a fresh copy of the draft's lists, so no later draft edit can change it.
     */
    AuthoringMap publish(String slug);

    /** The stored snapshot revision numbers for the map, ascending. Empty when it has none. */
    List<Integer> revisions(String slug);

    /** The immutable snapshot stored under {@code revision}, or empty when none is. */
    Optional<DraftMap> published(String slug, Integer revision);

    /**
     * Pins the map to an earlier published revision: {@code revision} is set to
     * {@code n} and {@code status} stays {@code PUBLISHED}, so the runtime serves
     * that snapshot. A revision the map never published is refused.
     */
    AuthoringMap rollback(String slug, int revision);

    /**
     * Withdraws the map from service: {@code status} becomes {@code DRAFT}. The
     * snapshots are kept, so a rollback can still reach them and a republish can
     * mint the next revision.
     */
    AuthoringMap unpublish(String slug);

    /**
     * Pins the map as the one the in-world runtime serves: {@code current}
     * becomes true and every other map's {@code current} is cleared. Only a map
     * whose status is {@code PUBLISHED} may be chosen, so a draft is refused with
     * a 422. Returns the updated shell.
     */
    AuthoringMap setCurrent(String slug);

    /**
     * The slug of the one map that is both {@code current} and {@code
     * PUBLISHED}, i.e. the map the legacy runtime route serves. Empty when no map
     * is current or the current map is no longer published.
     */
    Optional<String> currentSlug();
}
