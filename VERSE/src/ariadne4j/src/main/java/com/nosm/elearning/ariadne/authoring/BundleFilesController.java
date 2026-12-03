package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lists the inventory bundles an author may attach to a node, marking which
 * ones fit under the configured {@code iarMaxMb} cap. The Bundle type mirrors
 * Scene, so the payload mirrors {@code /api/authoring/scene-files}.
 */
@RestController
@RequestMapping("/api/authoring/bundle-files")
public class BundleFilesController {

    /** The picker payload: the cap in MB plus every bundle and its size verdict. */
    public record BundleFilesView(int maxMb, List<BundleFileView> files) {}

    /** One bundle's name, size, whether it fits the cap, and its preview thumbnail. */
    public record BundleFileView(String name, long sizeBytes, boolean allowed, String preview) {}

    private static final long BYTES_PER_MB = 1_048_576L;

    private final BundleFiles bundleFiles;
    private final SettingsStore settings;

    public BundleFilesController(BundleFiles bundleFiles, SettingsStore settings) {
        this.bundleFiles = bundleFiles;
        this.settings = settings;
    }

    @GetMapping
    public BundleFilesView list() {
        long maxMb = settings.load().intValue("iarMaxMb", 20);
        long capBytes = maxMb * BYTES_PER_MB;
        List<BundleFileView> files = bundleFiles.list().stream()
                .map(f -> new BundleFileView(f.name(), f.sizeBytes(),
                        f.sizeBytes() <= capBytes, f.preview()))
                .toList();
        return new BundleFilesView((int) maxMb, files);
    }
}
