package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.annotation.JsonInclude;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The ordered traversal link surface under a map: create, list in authoring
 * order, reorder, hide and delete. The store owns ids, orders and the stored
 * link; this controller shapes HTTP into store calls, enforces the live
 * {@code maxOptions} option cap (the one rule the store cannot see, because it
 * comes from instance settings) and renders the display {@code number} and the
 * duplicate-label warning the store does not carry.
 *
 * <p>Auth is deferred to a later slice, so every route here is open, exactly as
 * the node and map authoring routes are.
 */
@RestController
@RequestMapping("/api/authoring/maps/{slug}")
public class LinkController {

    private static final String MAX_OPTIONS = "maxOptions";
    private static final int DEFAULT_MAX_OPTIONS = 9;
    private static final String DUPLICATE_LABEL = "duplicate-link-label";

    private final MapStore store;
    private final SettingsStore settings;

    public LinkController(MapStore store, SettingsStore settings) {
        this.store = store;
        this.settings = settings;
    }

    @GetMapping("/nodes/{fromId}/links")
    public List<LinkView> list(@PathVariable String slug, @PathVariable int fromId) {
        List<MapLink> links = store.links(slug, fromId);
        List<LinkView> out = new ArrayList<>();
        for (MapLink l : links) {
            // A hidden link keeps its slot but is not offered, so it has no
            // number; the visible ones rank 1..n with no gap.
            out.add(view(l, l.hidden() ? 0 : rank(links, l.id()), null));
        }
        return out;
    }

    @PostMapping("/nodes/{fromId}/links")
    public ResponseEntity<LinkView> create(@PathVariable String slug, @PathVariable int fromId,
                                           @RequestBody LinkCreate body) {
        int max = settings.load().intValue(MAX_OPTIONS, DEFAULT_MAX_OPTIONS);
        long visible = store.links(slug, fromId).stream().filter(l -> !l.hidden()).count();
        if (visible >= max) {
            throw AuthoringException.unprocessable("a node may hold at most " + max + " options");
        }
        MapLink link = store.addLink(slug, fromId, body.toNodeId(), body.label());
        int number = rank(store.links(slug, fromId), link.id());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(view(link, number, duplicateWarnings(slug, fromId, link)));
    }

    @PatchMapping("/links/reorder")
    public List<LinkView> reorder(@PathVariable String slug, @RequestBody LinkReorder body) {
        store.reorderLinks(slug, body.fromNodeId(), body.ids());
        return list(slug, body.fromNodeId());
    }

    @PatchMapping("/links/{id}/hidden")
    public LinkView setHidden(@PathVariable String slug, @PathVariable int id,
                              @RequestBody LinkHidden body) {
        MapLink link = store.setLinkHidden(slug, id, body.hidden());
        return view(link, rank(store.links(slug, link.fromNodeId()), id), null);
    }

    @DeleteMapping("/links/{id}")
    public ResponseEntity<Void> delete(@PathVariable String slug, @PathVariable int id) {
        store.deleteLink(slug, id);
        return ResponseEntity.ok().build();
    }

    /**
     * The 1-based rank of a visible link among its node's links sorted by
     * {@code order}. The list is already in that order, so the rank is the
     * position among the visible entries; a hidden link ranks 0.
     */
    private int rank(List<MapLink> orderedLinks, int linkId) {
        int rank = 1;
        for (MapLink l : orderedLinks) {
            if (l.hidden()) {
                continue;
            }
            if (l.id() == linkId) {
                return rank;
            }
            rank++;
        }
        return 0;
    }

    private List<String> duplicateWarnings(String slug, int fromNodeId, MapLink added) {
        for (MapLink l : store.links(slug, fromNodeId)) {
            if (l.id() != added.id() && Objects.equals(l.label(), added.label())) {
                return List.of(DUPLICATE_LABEL);
            }
        }
        return null;
    }

    private LinkView view(MapLink l, int number, List<String> warnings) {
        return new LinkView(l.id(), l.label(), l.order(), number, l.hidden(),
                l.toNodeId(), l.condition(), warnings);
    }

    public record LinkCreate(Integer toNodeId, String label) {
    }

    public record LinkReorder(int fromNodeId, List<Integer> ids) {
    }

    public record LinkHidden(boolean hidden) {
    }

    /**
     * The link as the authoring UI sees it: the {@code number} is the render-time
     * rank, {@code targetRef} is the target node the runtime will jump to, and
     * {@code warnings} is present only when a rule fired but the write succeeded.
     */
    public record LinkView(int id, String label, int order, int number, boolean hidden,
                           Integer targetRef, Condition condition,
                           @JsonInclude(JsonInclude.Include.NON_NULL) List<String> warnings) {
    }
}
