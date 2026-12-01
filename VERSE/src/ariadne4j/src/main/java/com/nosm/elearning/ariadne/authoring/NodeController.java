package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

/**
 * The node authoring surface under a map: create, read, edit, move, visit-once
 * and delete. The store owns ids, revisions and status codes; this controller
 * only shapes HTTP into store calls and enforces the text budget the runtime's
 * 67 character media page imposes.
 *
 * <p>Auth is deferred to a later slice, so every route here is open, exactly as
 * the slice-1 settings write endpoint is.
 */
@RestController("authoringNodeController")
@RequestMapping("/api/authoring/maps/{slug}/nodes")
public class NodeController {

    private static final String TEXT_IMAGE_MODE = "textImageMode";
    private static final String MESSAGE_TEXT_BUDGET =
            "the text exceeds the 67 character media page budget";

    private final MapStore store;
    private final SettingsStore settings;

    public NodeController(MapStore store, SettingsStore settings) {
        this.store = store;
        this.settings = settings;
    }

    @GetMapping
    public List<MapNode> list(@PathVariable String slug) {
        return store.draft(slug)
                .orElseThrow(() -> AuthoringException.notFound("map not found: " + slug))
                .nodes().stream()
                .sorted(Comparator.comparingInt(MapNode::id))
                .toList();
    }

    @GetMapping("/{id}")
    public MapNode show(@PathVariable String slug, @PathVariable int id) {
        return store.node(slug, id)
                .orElseThrow(() -> AuthoringException.notFound("node not found: " + id));
    }

    @PostMapping
    public ResponseEntity<MapNode> create(@PathVariable String slug, @RequestBody NodeCreate body) {
        String text = checkedText(body.text());
        MapNode created = store.createNode(slug, body.title(), text,
                body.type(), body.x(), body.y());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}")
    public MapNode update(@PathVariable String slug, @PathVariable int id,
                          @RequestBody NodeUpdate body) {
        String text = checkedText(body.text());
        int expectedRevision = body.revision() == null ? 0 : body.revision();
        return store.updateNode(slug, id, body.title(), text, body.type(), expectedRevision);
    }

    @PatchMapping("/{id}/position")
    public MapNode move(@PathVariable String slug, @PathVariable int id,
                        @RequestBody NodePosition body) {
        return store.moveNode(slug, id, body.x(), body.y());
    }

    @PatchMapping("/{id}/visit-once")
    public MapNode visitOnce(@PathVariable String slug, @PathVariable int id,
                             @RequestBody NodeVisitOnce body) {
        return store.setVisitOnce(slug, id, body.visitOnce());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String slug, @PathVariable int id,
                                       @RequestParam(name = "confirm", defaultValue = "false")
                                       boolean confirm) {
        store.deleteNode(slug, id, confirm);
        return ResponseEntity.ok().build();
    }

    /**
     * Sanitizes text on its way into the store and refuses what the runtime
     * cannot present. A null text is left to the store, which keeps the stored
     * text on a partial update. The 67 character check is skipped when the image
     * mode is on, because the text becomes a picture; the hard limit always runs.
     *
     * @return the text to store, or null when the call carries no text
     */
    private String checkedText(String text) {
        String safe = TextBudget.safe(text);
        if (safe == null) {
            return null;
        }
        if (TextBudget.overLimit(safe)) {
            throw AuthoringException.unprocessable(TextBudget.MESSAGE_TOO_LONG);
        }
        boolean imagesOff = "off".equals(settings.load().value(TEXT_IMAGE_MODE));
        if (imagesOff && !TextBudget.fits67(safe)) {
            throw AuthoringException.unprocessable(MESSAGE_TEXT_BUDGET);
        }
        return safe;
    }

    public record NodeCreate(String title, String text, NodeType type, int x, int y) {
    }

    public record NodeUpdate(String title, String text, NodeType type, Integer revision) {
    }

    public record NodePosition(int x, int y) {
    }

    public record NodeVisitOnce(boolean visitOnce) {
    }
}
