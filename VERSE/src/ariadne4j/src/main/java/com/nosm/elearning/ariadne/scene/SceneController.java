package com.nosm.elearning.ariadne.scene;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nosm.elearning.ariadne.authoring.SceneFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * HTTP surface for the in-world surgical scene swap: merge-load a region scene
 * archive and unload it again, replaying the recorded object UUIDs. Exposed to
 * the LSL controller that drives swaps from inside the region.
 */
@RestController
@RequestMapping("/api/scene")
public class SceneController {

    private static final Logger log = LoggerFactory.getLogger(SceneController.class);

    public record SceneRequest(@JsonProperty("filename") String filename,
                                @JsonProperty("displace") boolean displace) {
        public SceneRequest(String filename) { this(filename, false); }
    }

    private final SceneRegionService service;
    private final SceneFiles sceneFiles;

    public SceneController(SceneRegionService service, SceneFiles sceneFiles) {
        this.service = service;
        this.sceneFiles = sceneFiles;
    }

    @PostMapping("/load")
    public ResponseEntity<?> load(@RequestBody SceneRequest req) {
        Optional<Path> archive = sceneFiles.resolve(req.filename());
        if (archive.isEmpty() || !Files.isRegularFile(archive.get())) {
            return ResponseEntity.status(422).body(Map.of("error",
                    "No such scene archive: " + req.filename()));
        }
        try {
            return ResponseEntity.ok(Map.of("loaded", service.loadScene(req.filename(), req.displace())));
        } catch (ConsoleException e) {
            // 502 for every console fault hid a plain 401 for hours; carry the reason
            log.warn("scene load failed for {}: {}", req.filename(), e.getMessage());
            return ResponseEntity.status(502)
                    .body(Map.of("error", "OpenSim console unavailable: " + e.getMessage()));
        }
    }

    @PostMapping("/unload")
    public ResponseEntity<?> unload(@RequestBody SceneRequest req) {
        Optional<Path> archive = sceneFiles.resolve(req.filename());
        if (archive.isEmpty()) {
            return ResponseEntity.status(422).body(Map.of("error",
                    "No such scene archive: " + req.filename()));
        }
        try {
            return ResponseEntity.ok(Map.of("deleted", service.unloadScene(req.filename())));
        } catch (ConsoleException e) {
            log.warn("scene unload failed for {}: {}", req.filename(), e.getMessage());
            return ResponseEntity.status(502)
                    .body(Map.of("error", "OpenSim console unavailable: " + e.getMessage()));
        }
    }
}
