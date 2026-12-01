package com.nosm.elearning.ariadne.scene;

import com.nosm.elearning.ariadne.authoring.SceneFiles;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

/**
 * Orchestrates loading and unloading a region scene archive through the
 * OpenSimulator console. A merge load regenerates every in-world object UUID,
 * so on load the freshly appeared UUIDs are recorded in the ledger and replayed
 * as {@code delete object id} commands on unload.
 */
@Component
public class SceneRegionService {

    private final OpenSimConsole console;
    private final SceneLedger ledger;
    private final SceneFiles sceneFiles;

    public SceneRegionService(OpenSimConsole console, SceneLedger ledger, SceneFiles sceneFiles) {
        this.console = console;
        this.ledger = ledger;
        this.sceneFiles = sceneFiles;
    }

    /** Loads an archive with merge and returns the count of newly created object UUIDs. */
    public int loadScene(String filename) {
        Path archive = sceneFiles.resolve(filename)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unresolvable scene archive: " + filename));
        String before = console.command(ShowObjectDiff.ENUMERATE);
        console.command("load oar --merge \"" + archive.toAbsolutePath() + "\"");
        String after = console.command(ShowObjectDiff.ENUMERATE);
        List<String> created = ShowObjectDiff.added(before, after);
        ledger.write(filename, created);
        return created.size();
    }

    /** Deletes every ledgered object UUID and returns the count. Missing ledger => zero. */
    public int unloadScene(String filename) {
        List<String> uuids = ledger.read(filename);
        for (String uuid : uuids) {
            console.command("delete object id " + uuid);
        }
        ledger.delete(filename);
        return uuids.size();
    }
}
