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
}
