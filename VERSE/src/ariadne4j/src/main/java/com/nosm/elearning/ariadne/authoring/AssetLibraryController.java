package com.nosm.elearning.ariadne.authoring;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Serves the downloaded asset corpus to the asset editor picker. The listing
 * says whether the type folder is organised as collections or loose files, so
 * the page can label the select without any guessing of its own. Each entry
 * carries the name of its preview image; the bytes come from
 * {@code /asset-image}, which refuses anything outside the type folder.
 */
@RestController
@RequestMapping("/api/authoring")
public class AssetLibraryController {

    private final AssetLibrary library;

    public AssetLibraryController(AssetLibrary library) {
        this.library = library;
    }

    /**
     * The types the editor may offer, in the order it lists them: the corpus
     * SL/VPD folders (sorted), then the folder-less VPDText, Scene and Bundle.
     * The page's type selector and its 3D legend both read this, so they cannot
     * disagree with the library the picker then fetches.
     */
    @GetMapping("/asset-types")
    public List<AssetLibrary.TypeInfo> types() {
        return library.types();
    }

    @GetMapping("/asset-library")
    public ResponseEntity<?> list(@RequestParam("type") String type) {
        return library.list(type)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.badRequest()
                        .body(Map.of("error", "unknown asset type", "type", type)));
    }

    /** Preview image for one entry: {@code images/<same stem>.jpg|png}. */
    @GetMapping("/asset-image")
    public ResponseEntity<?> image(@RequestParam("type") String type,
                                   @RequestParam("name") String name) {
        if (!AssetTypeRules.isFolderType(type)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "unknown asset type", "type", type));
        }
        return library.image(type, name)
                .<ResponseEntity<?>>map(file -> ResponseEntity.ok()
                        .contentType(mediaType(file))
                        .header("Cache-Control", "public, max-age=3600")
                        .body((Object) readAll(file)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static MediaType mediaType(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        return MediaType.IMAGE_JPEG;
    }

    private static byte[] readAll(Path file) {
        try {
            return java.nio.file.Files.readAllBytes(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
