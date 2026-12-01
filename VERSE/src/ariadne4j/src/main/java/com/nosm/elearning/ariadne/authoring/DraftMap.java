package com.nosm.elearning.ariadne.authoring;

import java.util.List;
import java.util.Map;

/**
 * The whole of a map at one instant: the map shell plus every node, link,
 * asset, counter and counter effect that hangs off it. It is the single
 * aggregate the validator, publish and the runtime all read, so a snapshot is
 * just an immutable copy of these lists and maps.
 *
 * <p>The records inside are already immutable, so a {@code DraftMap} shallow
 * copy of the collections is a deep copy of the graph. {@code assets} and
 * {@code effects} are keyed by node id and hold only the nodes that have any.
 */
public record DraftMap(AuthoringMap map, List<MapNode> nodes, List<MapLink> links,
                       Map<Integer, List<NodeAsset>> assets, List<Counter> counters,
                       Map<Integer, List<NodeCounterEffect>> effects) {
}
