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
}
