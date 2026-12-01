package com.nosm.elearning.ariadne.authoring;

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

import java.util.List;

/**
 * The ordered Ariadne asset surface under a node: create, list in authoring
 * order, reorder and delete. The store owns ids, orders and every type, target
 * and size rule, so this controller only shapes HTTP into store calls.
 *
 * <p>Auth is deferred to a later slice, so every route here is open, exactly as
 * the node and link authoring routes are.
 */
@RestController
@RequestMapping("/api/authoring/maps/{slug}/nodes/{id}/assets")
public class AssetController {

    private final MapStore store;

    public AssetController(MapStore store) {
        this.store = store;
    }

    @GetMapping
    public List<NodeAsset> list(@PathVariable String slug, @PathVariable int id) {
        return store.assets(slug, id);
    }

    @PostMapping
    public ResponseEntity<NodeAsset> create(@PathVariable String slug, @PathVariable int id,
                                            @RequestBody AssetCreate body) {
        NodeAsset created = store.addAsset(slug, id, body.type(), body.name(),
                body.value(), body.target());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/reorder")
    public List<NodeAsset> reorder(@PathVariable String slug, @PathVariable int id,
                                   @RequestBody AssetReorder body) {
        store.reorderAssets(slug, id, body.ids());
        return store.assets(slug, id);
    }

    @DeleteMapping("/{assetId}")
    public ResponseEntity<Void> delete(@PathVariable String slug, @PathVariable int id,
                                       @PathVariable int assetId) {
        store.removeAsset(slug, id, assetId);
        return ResponseEntity.ok().build();
    }

    /** The body of {@code POST .../assets}: the type, name, value and target. */
    public record AssetCreate(String type, String name, String value, String target) {
    }

    /** The body of {@code PATCH .../assets/reorder}: the asset ids in the new order. */
    public record AssetReorder(List<Integer> ids) {
    }
}
