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

    private static final String SCENE_TYPE = "Scene";
    private static final String BUNDLE_TYPE = "Bundle";
    private static final long BYTES_PER_MB = 1_048_576L;

    private final MapStore store;
    private final SceneFiles sceneFiles;
    private final BundleFiles bundleFiles;
    private final SettingsStore settings;

    public AssetController(MapStore store, SceneFiles sceneFiles, BundleFiles bundleFiles,
                           SettingsStore settings) {
        this.store = store;
        this.sceneFiles = sceneFiles;
        this.bundleFiles = bundleFiles;
        this.settings = settings;
    }

    @GetMapping
    public List<NodeAsset> list(@PathVariable String slug, @PathVariable int id) {
        return store.assets(slug, id);
    }

    @PostMapping
    public ResponseEntity<NodeAsset> create(@PathVariable String slug, @PathVariable int id,
                                            @RequestBody AssetCreate body) {
        if (SCENE_TYPE.equals(body.type())) {
            validateScene(body.value());
        }
        if (BUNDLE_TYPE.equals(body.type())) {
            validateBundle(body.value());
        }
        NodeAsset created = store.addAsset(slug, id, body.type(), body.name(),
                body.value(), body.target(), Boolean.TRUE.equals(body.displace()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * A scene value must name a real archive in the scene folder and fit under
     * {@code oarMaxMb}. The store already accepts any Scene value (it treats it
     * like a VPD type), so this write-time guard is the only thing keeping an
     * oversized or phantom OAR from being recorded until the in-world slice
     * actually loads it.
     */
    private void validateScene(String value) {
        long maxMb = settings.load().intValue("oarMaxMb", 80);
        SceneFiles.SceneFile match = sceneFiles.list().stream()
                .filter(f -> f.name().equals(value))
                .findFirst()
                .orElseThrow(() -> AuthoringException.unprocessable(
                        "scene file " + value + " is not in the scene folder"));
        if (match.sizeBytes() > maxMb * BYTES_PER_MB) {
            throw AuthoringException.unprocessable(
                    "scene " + value + " exceeds the " + maxMb + " MB cap");
        }
    }

    /**
     * A bundle value must name a real archive in the bundle folder and fit under
     * {@code iarMaxMb}, the same write-time guard Scene gets: the store accepts
     * any Bundle value, so this is what keeps a phantom or oversized IAR out.
     */
    private void validateBundle(String value) {
        long maxMb = settings.load().intValue("iarMaxMb", 20);
        BundleFiles.BundleFile match = bundleFiles.list().stream()
                .filter(f -> f.name().equals(value))
                .findFirst()
                .orElseThrow(() -> AuthoringException.unprocessable(
                        "bundle file " + value + " is not in the bundle folder"));
        if (match.sizeBytes() > maxMb * BYTES_PER_MB) {
            throw AuthoringException.unprocessable(
                    "bundle " + value + " exceeds the " + maxMb + " MB cap");
        }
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

    /**
     * The body of {@code POST .../assets}: the type, name, value and target,
     * plus an optional {@code displace} flag for Scene assets (defaults false).
     */
    public record AssetCreate(String type, String name, String value, String target,
                              Boolean displace) {
    }

    /** The body of {@code PATCH .../assets/reorder}: the asset ids in the new order. */
    public record AssetReorder(List<Integer> ids) {
    }
}
