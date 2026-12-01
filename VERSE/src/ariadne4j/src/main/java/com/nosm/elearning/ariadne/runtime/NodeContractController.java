package com.nosm.elearning.ariadne.runtime;

import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * Serves one published node as the XML the in-world controller parses. The cap
 * ({@code max}) is read from settings on every request, so a settings write is
 * visible without a restart. The map check runs before the node check, so an
 * unknown map always answers "map not found".
 */
@RestController
public class NodeContractController {

    private static final String XML = "application/xml;charset=UTF-8";

    private final NodeLibrary library;
    private final SettingsStore settings;
    private final NodeXmlWriter writer;

    public NodeContractController(NodeLibrary library, SettingsStore settings, NodeXmlWriter writer) {
        this.library = library;
        this.settings = settings;
        this.writer = writer;
    }

    @GetMapping(value = "/api/map/{slug}/node/{nodeId}", produces = XML)
    public ResponseEntity<String> node(@PathVariable String slug, @PathVariable int nodeId,
            @RequestParam(required = false, defaultValue = "anonymous") String sessionId) {
        if (!library.hasMap(slug)) {
            return notFound("map not found");
        }
        Optional<NodeView> view = library.publishedNode(slug, nodeId);
        if (view.isEmpty()) {
            return notFound("node not found");
        }
        InstanceSettings current = settings.load();
        int max = current.intValue("maxOptions", 9);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(XML))
                .body(writer.toXml(view.get(), sessionId, max, textImage(view.get(), current)));
    }

    /**
     * The card the node carries, if any. The image mode is read per request like
     * the cap, so turning the mode off stops the element being emitted at once,
     * and the url is only advertised while the rendered file is really there.
     */
    private static TextImage textImage(NodeView view, InstanceSettings settings) {
        String url = view.textImageUrl();
        if (url == null || url.isBlank() || "off".equalsIgnoreCase(settings.value("textImageMode"))) {
            return TextImage.none();
        }
        return new TextImage(url, settings.intValue("textImageSeconds", 6));
    }

    /**
     * The legacy route the in-world controller still calls. It resolves the
     * catalog's current map and serves a byte-identical body to the scoped
     * route; with no current map it is a 409 conflict, not a 404.
     */
    @GetMapping(value = "/api/node/{nodeId}", produces = XML)
    public ResponseEntity<String> legacyNode(@PathVariable int nodeId,
            @RequestParam(required = false, defaultValue = "anonymous") String sessionId) {
        Optional<String> slug = library.currentMapSlug();
        if (slug.isEmpty()) {
            return ResponseEntity.status(409)
                    .contentType(MediaType.parseMediaType(XML))
                    .body(NodeXmlWriter.error(409, "no current map"));
        }
        return node(slug.get(), nodeId, sessionId);
    }

    private ResponseEntity<String> notFound(String text) {
        return ResponseEntity.status(404)
                .contentType(MediaType.parseMediaType(XML))
                .body(NodeXmlWriter.error(404, text));
    }
}
