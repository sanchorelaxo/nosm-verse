package com.nosm.elearning.ariadne.authoring;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The map CRUD surface of the authoring API. Every route speaks JSON and
 * delegates to the {@link MapStore} port; the store owns the slug, the
 * lifecycle status and the revision, so the controller only shapes the HTTP
 * request into a store call and returns the stored map. Failures are raised as
 * {@link AuthoringException} by the store and turned into the matching status by
 * {@link AuthoringExceptionHandler}.
 */
@RestController
@RequestMapping("/api/authoring/maps")
public class MapController {

    // Slice 1 has no roles yet, so every map records the same placeholder author.
    private static final String AUTHOR = "author";

    private final MapStore store;

    public MapController(MapStore store) {
        this.store = store;
    }

    @GetMapping
    public List<AuthoringMap> list() {
        return store.maps();
    }

    @GetMapping("/{slug}")
    public AuthoringMap show(@PathVariable String slug) {
        return store.map(slug)
                .orElseThrow(() -> AuthoringException.notFound("map not found: " + slug));
    }

    @PostMapping
    public ResponseEntity<AuthoringMap> create(@RequestBody MapCreate body) {
        AuthoringMap created = store.createMap(body.name(), body.summary(), AUTHOR);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{slug}")
    public AuthoringMap rename(@PathVariable String slug, @RequestBody MapRename body) {
        return store.renameMap(slug, body.name());
    }

    @PostMapping("/{slug}/duplicate")
    public ResponseEntity<AuthoringMap> duplicate(@PathVariable String slug, @RequestBody MapRename body) {
        AuthoringMap copy = store.duplicate(slug, body.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(copy);
    }

    @PostMapping("/{slug}/archive")
    public AuthoringMap archive(@PathVariable String slug) {
        return store.archive(slug);
    }

    /** The body of {@code POST /api/authoring/maps}. */
    public record MapCreate(String name, String summary) {
    }

    /** The body of {@code PATCH} and {@code POST .../duplicate}: a new name only. */
    public record MapRename(String name) {
    }
}
