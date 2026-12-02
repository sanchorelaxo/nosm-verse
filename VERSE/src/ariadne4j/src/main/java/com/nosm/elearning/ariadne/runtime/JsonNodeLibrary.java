package com.nosm.elearning.ariadne.runtime;

import org.springframework.beans.factory.annotation.Value;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * A {@link NodeLibrary} over a JSON {@link MapCatalog}. The catalog is read per
 * request from {@code ${ariadne.catalog.file}} (default {@code data/catalog.json}).
 * A file that is absent is an empty library (the app boots and the route answers
 * "map not found"); a file that is present but malformed fails loudly.
 *
 * <p>It is no longer a Spring bean: the runtime read side is now served by the
 * authoring store ({@code AriadneNodeLibrary}). This adapter stays in the tree
 * for the JSON-catalog contract and is constructed directly where it is used.
 */
public class JsonNodeLibrary implements NodeLibrary {

    private final Path path;

    public JsonNodeLibrary(@Value("${ariadne.catalog.file:data/catalog.json}") String path) {
        this.path = Path.of(path);
    }

    private MapCatalog catalog() {
        return Files.exists(path) ? MapCatalog.load(path) : MapCatalog.empty();
    }

    @Override
    public Optional<NodeView> publishedNode(String mapSlug, int nodeId) {
        return catalog().node(mapSlug, nodeId);
    }

    @Override
    public Optional<String> currentMapSlug() {
        return catalog().current();
    }

    @Override
    public boolean hasMap(String mapSlug) {
        return catalog().hasMap(mapSlug);
    }

    @Override
    public List<PublishedMap> publishedMaps() {
        // The JSON catalog has no display names, so the slug stands in as the name.
        return catalog().slugs().stream()
                .sorted()
                .map(slug -> new PublishedMap(slug, slug))
                .toList();
    }
}
