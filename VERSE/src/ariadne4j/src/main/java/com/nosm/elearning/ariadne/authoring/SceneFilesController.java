package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lists the region scene archives an author may attach to a node, marking which
 * ones fit under the configured {@code oarMaxMb} cap. Read-only and unauth
 * like the rest of the authoring API for now.
 */
@RestController
@RequestMapping("/api/authoring/scene-files")
public class SceneFilesController {

    /** The picker payload: the cap in MB plus every scene and its size verdict. */
    public record SceneFilesView(int maxMb, List<SceneFileView> files) {}

    /** One scene's name, size, whether it fits the cap, and its preview thumbnail. */
    public record SceneFileView(String name, long sizeBytes, boolean allowed, String preview) {}

    private static final long BYTES_PER_MB = 1_048_576L;

    private final SceneFiles sceneFiles;
    private final SettingsStore settings;

    public SceneFilesController(SceneFiles sceneFiles, SettingsStore settings) {
        this.sceneFiles = sceneFiles;
        this.settings = settings;
    }

    @GetMapping
    public SceneFilesView list() {
        long maxMb = settings.load().intValue("oarMaxMb", 80);
        long capBytes = maxMb * BYTES_PER_MB;
        List<SceneFileView> files = sceneFiles.list().stream()
                .map(f -> new SceneFileView(f.name(), f.sizeBytes(),
                        f.sizeBytes() <= capBytes, f.preview()))
                .toList();
        return new SceneFilesView((int) maxMb, files);
    }
}
