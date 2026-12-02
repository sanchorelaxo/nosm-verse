package com.nosm.elearning.ariadne.scene;

import com.nosm.elearning.ariadne.authoring.SceneFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Orchestrates loading and unloading a region scene archive through the
 * OpenSimulator console. A merge load regenerates every in-world object UUID,
 * so on load the freshly appeared UUIDs are recorded in the ledger and replayed
 * as {@code delete object id} commands on unload.
 *
 * <p>A displacement load ({@code load oar}, no {@code --merge}) deletes every
 * object in the region first, which used to take the Ariadne controller prim
 * with it on every swap. Before such a load the region is snapshotted and the
 * preserved objects (name prefix {@code Ariadne} by default) are merged back
 * afterwards, so a swap only replaces the scene it was meant to replace.
 */
@Component
public class SceneRegionService {

    private static final Logger log = LoggerFactory.getLogger(SceneRegionService.class);

    /** Minimum interval between two loads of the SAME archive. A load re-fired
     * within this window (the scene-swap replay loop) is dropped, not run. */
    private static final long RELOAD_GUARD_MS = 10_000L;

    private final OpenSimConsole console;
    private final SceneLedger ledger;
    private final SceneFiles sceneFiles;
    private final ScenePreserver preserver;
    private final LongSupplier nowMillis;

    private String lastLoadedName;
    private long lastLoadedAtMillis;

    @org.springframework.beans.factory.annotation.Autowired
    public SceneRegionService(OpenSimConsole console, SceneLedger ledger, SceneFiles sceneFiles) {
        this(console, ledger, sceneFiles, new ScenePreserver(), System::currentTimeMillis);
    }

    SceneRegionService(OpenSimConsole console, SceneLedger ledger, SceneFiles sceneFiles,
                       ScenePreserver preserver) {
        this(console, ledger, sceneFiles, preserver, System::currentTimeMillis);
    }

    SceneRegionService(OpenSimConsole console, SceneLedger ledger, SceneFiles sceneFiles,
                       ScenePreserver preserver, LongSupplier nowMillis) {
        this.console = console;
        this.ledger = ledger;
        this.sceneFiles = sceneFiles;
        this.preserver = preserver;
        this.nowMillis = nowMillis;
    }

    /** Convenience: merge load (backward compat). */
    public int loadScene(String filename) {
        return loadScene(filename, false);
    }

    /** Loads an archive and returns the count of newly created object UUIDs.
     * When {@code displace} is true the load replaces existing objects (no --merge)
     * while the preserved objects are captured first and merged back afterwards;
     * the default additive behavior appends objects with {@code load oar --merge}.
     * Serialized: two swaps at once would snapshot each other's half-loaded
     * region and delete objects neither of them owns. */
    public synchronized int loadScene(String filename, boolean displace) {
        long now = nowMillis.getAsLong();
        if (filename.equals(lastLoadedName) && now - lastLoadedAtMillis < RELOAD_GUARD_MS) {
            log.info("Ignoring redundant scene load of {} ({} ms since last load, guard {} ms)",
                    filename, now - lastLoadedAtMillis, RELOAD_GUARD_MS);
            return 0;
        }
        Path archive = sceneFiles.resolve(filename)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unresolvable scene archive: " + filename));
        String before = console.command(ShowObjectDiff.ENUMERATE);
        ScenePreserver.Capture capture = null;
        if (displace && !preserver.archiveHasPreserved(archive)) {
            capture = preserver.capture(console, archive.toAbsolutePath().getParent());
        }
        if (displace) {
            console.command("load oar \"" + archive.toAbsolutePath() + "\"");
        } else {
            console.command("load oar --merge \"" + archive.toAbsolutePath() + "\"");
        }
        String after = console.command(ShowObjectDiff.ENUMERATE);
        List<String> created = ShowObjectDiff.added(before, after);
        ledger.write(filename, created);
        if (capture != null) {
            restorePreserved(capture);
        }
        lastLoadedName = filename;
        lastLoadedAtMillis = nowMillis.getAsLong();
        return created.size();
    }

    /**
     * Merges the preserved objects back. The ledger was already written, so the
     * restored objects never enter it and no later unload deletes them. On
     * failure the archive is kept and its path logged for a manual merge.
     */
    private void restorePreserved(ScenePreserver.Capture capture) {
        try {
            console.command("load oar --merge \"" + capture.preserve().toAbsolutePath() + "\"");
            discard(capture);
        } catch (RuntimeException | IOException e) {
            log.error("Could not restore the preserved objects from {}: {}. "
                            + "The full region snapshot is kept at {}",
                    capture.preserve().toAbsolutePath(), e.toString(),
                    capture.snapshot().toAbsolutePath());
        }
    }

    private void discard(ScenePreserver.Capture capture) throws IOException {
        Files.deleteIfExists(capture.preserve());
        Files.deleteIfExists(capture.snapshot());
    }

    /** Deletes every ledgered object UUID and returns the count. Missing ledger => zero. */
    public synchronized int unloadScene(String filename) {
        List<String> uuids = ledger.read(filename);
        for (String uuid : uuids) {
            console.command("delete object id " + uuid);
        }
        ledger.delete(filename);
        return uuids.size();
    }
}