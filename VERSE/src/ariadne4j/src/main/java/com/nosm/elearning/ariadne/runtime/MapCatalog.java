package com.nosm.elearning.ariadne.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A published-map catalog read from one JSON file: a {@code current} slug and a
 * {@code maps} object keyed by slug then node id. Missing or malformed input
 * fails with one clear message rather than a null pointer.
 */
public class MapCatalog {

    private final Map<String, Map<String, NodeView>> maps;
    private final String current;

    private MapCatalog(Map<String, Map<String, NodeView>> maps, String current) {
        this.maps = maps;
        this.current = current;
    }

    public static MapCatalog empty() {
        return new MapCatalog(new LinkedHashMap<>(), null);
    }

    public static MapCatalog load(Path path) {
        // A missing path throws NoSuchFileException from readAllBytes and lands in
        // the same catch below, so no separate existence check is needed here.
        JsonNode root;
        try {
            root = new ObjectMapper().readTree(Files.readAllBytes(path));
        } catch (IOException e) {
            throw new IllegalStateException("catalog not readable: " + path, e);
        }
        JsonNode mapsNode = root.path("maps");
        if (!mapsNode.isObject()) {
            throw new IllegalStateException("catalog not readable: " + path);
        }
        Map<String, Map<String, NodeView>> maps = new LinkedHashMap<>();
        for (Iterator<String> slugs = mapsNode.fieldNames(); slugs.hasNext(); ) {
            String slug = slugs.next();
            JsonNode nodes = mapsNode.get(slug).path("nodes");
            Map<String, NodeView> byId = new LinkedHashMap<>();
            if (nodes.isObject()) {
                for (Iterator<String> ids = nodes.fieldNames(); ids.hasNext(); ) {
                    String id = ids.next();
                    byId.put(id, toView(Integer.parseInt(id), nodes.get(id)));
                }
            }
            maps.put(slug, byId);
        }
        String current = root.path("current").isNull() ? null : root.path("current").asText(null);
        return new MapCatalog(maps, current);
    }

    private static NodeView toView(int nodeId, JsonNode node) {
        List<OptionLink> links = new ArrayList<>();
        for (JsonNode link : node.path("links")) {
            links.add(new OptionLink(link.path("id").asInt(),
                    link.path("ref").asInt(), link.path("label").asText()));
        }
        List<AriadneAsset> assets = new ArrayList<>();
        for (JsonNode asset : node.path("assets")) {
            assets.add(new AriadneAsset(asset.path("id").asInt(), asset.path("type").asText(),
                    asset.path("name").asText(), asset.path("value").asText(),
                    asset.path("target").asText(), asset.path("displace").asBoolean(false)));
        }
        return new NodeView(nodeId, node.path("label").asText(), node.path("title").asText(),
                node.path("content").asText(), node.path("terminal").asBoolean(false), links, assets);
    }

    public Optional<NodeView> node(String slug, int id) {
        Map<String, NodeView> byId = maps.get(slug);
        return byId == null ? Optional.empty() : Optional.ofNullable(byId.get(String.valueOf(id)));
    }

    public Optional<String> current() {
        return Optional.ofNullable(current);
    }

    public boolean hasMap(String slug) {
        return maps.containsKey(slug);
    }

    /** The published map slugs, in catalog (insertion) order. */
    public List<String> slugs() {
        return new ArrayList<>(maps.keySet());
    }
}
