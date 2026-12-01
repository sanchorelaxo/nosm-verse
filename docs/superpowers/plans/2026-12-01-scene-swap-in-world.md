# In-World Scene Swap (OAR Load + Unload) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a learner who walks into a node carrying a `Scene` asset swap the region to that scene. The region console merges the scene's OAR into the region, and a matching "unload" removes exactly the objects that merge added, so the previous scene is cleared before the next one loads and the Ariadne controller prims are never touched. This is the in-world slice the scene-assets plan deferred.

**Architecture:** A new `SceneRegionService` drives the OpenSimulator REST console (the same `/StartSession` `/SessionCommand` `/ReadResponses` protocol the local `opensim_console.py` uses). Loading a scene is `load oar --merge <abs-path>`; because the OAR loader calls `ResetIDs()` on every object (`ArchiveReadRequest.cs:718`), the restored objects get fresh UUIDs, so the service snapshots `show object` before and after the merge and records the new UUIDs as that scene's ledger (a JSON file beside the archive). Unloading replays the ledger with one `delete object id <uuid>` per entry — the only delete variant that runs without an interactive confirmation (`ObjectCommandsModule.cs`, `requireConfirmation = false`; the `owner`/`creator`/`name` variants all `Prompt()`). Plain `--merge` does not touch terrain unless `--merge-terrain`, so scene swaps never fight over the region terrain. The controller triggers a swap through `curl`-style `llHTTPRequest` to two unauthenticated endpoints, `POST /api/scene/load` and `POST /api/scene/unload`, chaining unload-then-load in its `http_response` handler.

**Tech Stack:** Java 21, Spring Boot 3.2.0 (Spring MVC / MockMvc). A plain JDK `HttpClient` (no new dependency) for the console. LSL in `controller.lsl` + one config key in `AriadneConfig.txt`. `gherkin-official` for spec validation.

**Spec:** `docs/specs/ariadne-node-editor/features/15-scene-swap-in-world.feature`

## Global Constraints

- Java 21 (`release 21` on a JDK 25 toolchain); build offline with `mvn -B -o` from `VERSE/src/ariadne4j`.
- Console endpoint, user, and password come only from properties `opensim.console.url` (default `http://127.0.0.1:9000`), `opensim.console.user`, `opensim.console.pass` (env overrides `OPENSIM_CONSOLE_URL`/`OPENSIM_CONSOLE_USER`/`OPENSIM_CONSOLE_PASS`). No hardcoded `Test`/`secret` or any credential fallback; empty user/pass means send no Authorization header.
- The scene folder and filename guard are the ones the scene-assets slice already built (`ariadne.oar.dir`, exact `*.oar`/`*.tgz` match, no path separators or `..`). Reuse them; do not re-derive a second path rule. The resolver is `SceneFiles` (`com.nosm.elearning.ariadne.authoring`); add ONE public method there, `Optional<Path> resolve(String filename)` returning `dir.resolve(filename)` only when the name matches the exact archive rule and contains no `/`, `\`, or `..` — Tasks 3 and 4 both call it.
- Object UUID enumeration for the ledger diff is the console command `show object pos <x1,y1,z1> <x2,y2,z2>` with each vector comma-separated and sent WITHOUT `--full` (full mode would also list part UUIDs). Use the whole region box, e.g. `show object pos 0,0,0 256,256,4096` for the standard 1x1 region (confirm the live region size once in Task 7). Parsed output is one line `UUID : <uuid>` per object group (then an `N object(s) found` trailer; `ConsoleDisplayList` renders the key left-padded with the divider `" : "`, hence the whitespace-tolerant regex); extract with the regex `UUID\s*:\s*([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})`. `delete object id` targets group UUIDs, which is exactly what non-full `show object` returns.
- The two endpoints are `POST /ariadne/api/scene/load` and `POST /ariadne/api/scene/unload`, bodies `{"filename": "..."}`, unauthenticated, returning `200` with a JSON count (`{"loaded": N}` / `{"deleted": N}`); a bad or missing file is `422`.
- Loads and unloads are idempotent and safe to run twice: each merge re-records a fresh ledger, and unloading a scene with no ledger is a `200` with `deleted: 0`.
- The scene ledger lives at `<ariadne.oar.dir>/<basename>.ledger.json` (basename = filename minus its final `.oar`/`.tgz`). It is a plain JSON array of UUID strings. Unload deletes it after replaying.
- The controller keeps the current scene filename in a script variable (`gScenePrev`) and swaps only when a node's Scene value differs from it.
- No new frontend tooling, no fork of OLab4, no changes to terrain handling.

## Review Focus

- **The UUIDs a merge creates are not the OAR's.** The loader regenerates IDs, so "delete by filename UUID" would silently delete nothing. The ledger must record the `show object` post-load diff, not the archive contents. Pinned by Task 3's fake-console test injecting distinct before/after UUID sets.
- **A crafted filename must not escape the scene folder.** The `/api/scene/load` and `/unload` path guard must reuse the exact-match rule and reject `..` and separators before any console call. Pinned by the `../secret.tgz` scenario.
- **The delete must be the confirmation-free variant.** `delete object id` deletes immediately; `delete object owner`/`creator`/`name` block on a `Prompt`. Pinned by asserting the console command string uses `id`, not `owner`.
- **The console round-trip must be synchronous and surfaced.** A 200 means the merge or deletes finished; a console error must surface as a 502, not a silent no-op, or the controller will think the scene changed when it has not. Pinned by Task 1's error-path test.
- **LSL swap ordering.** Unload of the previous scene must complete before the load of the next is issued, or the region briefly holds two scenes. Pinned in Task 5 by chaining load inside the unload `http_response` (or, when there is no previous scene, issuing load directly).

---

### Task 1: REST console client

**Files:**
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/OpenSimConsoleClient.java`
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/OpenSimConsoleProperties.java`
- Modify: `VERSE/src/ariadne4j/src/main/resources/application.properties` (append the three `opensim.console.*` keys, documented with their defaults)
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/scene/OpenSimConsoleClientTest.java` (JDK `com.sun.net.httpserver.HttpServer` stub, no new dependency)

**Interfaces:**
- Consumes: `opensim.console.url/user/pass` properties.
- Produces: `String command(String regionCommand)` that POSTs `/StartSession/`, then `/SessionCommand/`, then reads `/ReadResponses/{ID}/`, returning the console text; throws `ConsoleException` (unchecked) on non-2xx or an unreachable console.

- [ ] **Step 1: Write the failing test** — start an `HttpServer` on an ephemeral port, point `opensim.console.url` at it, and assert `command("load oar --merge /x/lobby.tgz")` issues a start-session then a command request and returns the body served by the stub.
- [ ] **Step 2: Run it to see it fail** — `mvn -B -o -Dtest=OpenSimConsoleClientTest test` (no class yet, compile fails).
- [ ] **Step 3: Implement** the three-call client with the JDK HttpClient, base64 Basic auth only when user and pass are non-empty.
- [ ] **Step 4: Add the error path test** (stub returns 403 / refuses to connect) asserting a `ConsoleException`, then run to green.
- [ ] **Step 5: Commit** `feat(scene): REST console client with no credential fallback`.

---

### Task 2: Scene ledger read/write

**Files:**
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/SceneLedger.java`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/scene/SceneLedgerTest.java`

**Interfaces:**
- Consumes: `ariadne.oar.dir`, the filename.
- Produces: `List<String> read(filename)`, `void write(filename, List<String> uuids)`, `void delete(filename)`, `Path ledgerPath(filename)`; a missing ledger reads as an empty list; the basename strips only the final `.oar`/`.tgz`.

- [ ] **Step 1: Write failing tests** for write-then-read round-trip, missing-read-as-empty, delete-removes-file, and basename derivation (`OAR-WelcomeCenter(1X1).tgz` -> `OAR-WelcomeCenter(1X1).ledger.json`).
- [ ] **Step 2: Run** `mvn -B -o -Dtest=SceneLedgerTest test` to see failures.
- [ ] **Step 3: Implement** with plain `java.nio.file` and a JSON string join/split (no new dependency).
- [ ] **Step 4: Run to green, then commit** `feat(scene): scene object-UUID ledger persisted beside the archive`.

---

### Task 3: `SceneRegionService` (load + unload)

**Files:**
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/SceneRegionService.java`
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/ShowObjectDiff.java` (parse `show object` output into UUIDs and diff two snapshots)
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/scene/SceneRegionServiceTest.java` (a `FakeConsole` implementing the client's interface; no real console)

**Interfaces:**
- Consumes: `OpenSimConsoleClient`, `SceneLedger`, `SceneFiles.resolve(filename)` (the new resolver from the global constraints).
- Produces: `int loadScene(filename)` (snapshot `show object pos 0,0,0 256,256,4096`, then `load oar --merge <abs-path>`, snapshot again, diff, write ledger, return count) and `int unloadScene(filename)` (read ledger, `delete object id <uuid>` each, delete ledger, return count).

- [ ] **Step 1: Write failing tests** with a `FakeConsole` whose `show object` returns a fixed listing and whose command log is inspectable: (a) load issues `load oar --merge <abs>` and writes only the newly-appeared UUIDs; (b) unload issues `delete object id <uuid>` per ledger entry and none other; (c) unload with no ledger returns 0 and touches nothing; (d) a console failure propagates (no ledger written).
- [ ] **Step 2: Run** `mvn -B -o -Dtest=SceneRegionServiceTest test` to see failures.
- [ ] **Step 3: Implement** `ShowObjectDiff` (parse UUIDs, subtract before-set), `loadScene`, `unloadScene`.
- [ ] **Step 4: Run to green, then commit** `feat(scene): merge-then-ledger load and ledger-replay unload`.

---

### Task 4: `SceneRegionController` endpoints

**Files:**
- New: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/scene/SceneRegionController.java`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/scene/SceneRegionControllerTest.java` (MockMvc + a mocked `SceneRegionService`)

**Interfaces:**
- Consumes: `SceneRegionService`.
- Produces: `POST /ariadne/api/scene/load` and `/scenes/unload` -> `POST /ariadne/api/scene/unload`, each reading `{"filename": "..."}`, returning `{"loaded": N}` / `{"deleted": N}`, mapping a missing/foreign filename to `422` and a console failure to `502`.

- [ ] **Step 1: Write failing controller tests** mirroring the feature scenarios: valid load returns 200 with count; missing file returns 422; `../secret.tgz` returns 422 and the service is never invoked; unload with no ledger returns 0.
- [ ] **Step 2: Run** `mvn -B -o -Dtest=SceneRegionControllerTest test` to see failures.
- [ ] **Step 3: Implement** the controller, reusing the scene-folder filename validation already present for authoring.
- [ ] **Step 4: Run the full suite** `mvn -B -o test` (expect the prior 172 plus the new scene tests, all green), then commit `feat(scene): load/unload endpoints for the region swap`.

---

### Task 5: `controller.lsl` Scene dispatch + config

**Files:**
- Modify: `VERSE/src/ariadne/lsl/controller.lsl` (add a `"scene"` branch in `parseFeed` near the vpd clauses at ~1319-1339, and an `http_response` chain that runs unload-then-load)
- Modify: `VERSE/src/ariadne/lsl/AriadneConfig.txt` (add `gSceneURL=http://127.0.0.1:8080/ariadne/api/scene`)

**Interfaces:**
- Consumes: the parsed `type` / `value` (the OAR filename) from a node's Scene asset; `gScenePrev` (new script global); `gSceneURL` from config.
- Produces: on a Scene asset whose value differs from `gScenePrev`, POST `/load` with the new filename (or first `/unload` of the old one, then `/load`); set `gScenePrev` on success. No chat-channel Holodeck command is sent.

- [ ] **Step 1: Add** `string gScenePrev = "";` near the other asset-tracked globals; verify the script still compiles logically (no LSL compiler in CI — this task is validated by the in-world run in Task 7, and by a grep that `parseFeed` now reaches a `llToLower(type) == "scene"` branch).
- [ ] **Step 2: Add** the `"scene"` branch that POSTs to `gSceneURL + "/load"` (or `/unload` then `/load`) with the JSON body, and the matching `http_response` handler.
- [ ] **Step 3: Add** `gSceneURL` to `AriadneConfig.txt`; keep `gHolodeckChatChannel`/`gHolodeckAPIChannel` in place (legacy, unused for this path).
- [ ] **Step 4: Commit** `feat(scene): controller swaps region scene on a Scene asset`.

---

### Task 6: Spec validation

**Files:**
- New (already written): `docs/specs/ariadne-node-editor/features/15-scene-swap-in-world.feature`

- [ ] **Step 1:** Run the repo's spec validator over `features/15-scene-swap-in-world.feature` and fix any Gherkin errors.
- [ ] **Step 2:** Confirm controller tests trace one-to-one to the feature scenarios (spec-to-code compliance).
- [ ] **Step 3: Commit** `docs(spec): scene swap in-world feature`.

---

### Task 7: Run it through in-world

Where the user's goal lands: exercise the real traversal on the live region.

- [ ] **Step 1:** Export `OPENSIM_CONSOLE_URL`/`USER`/`PASS` (matching the running `OpenSim.ini` **rest** console) and restart ariadne4j on `8080`.
- [ ] **Step 2:** Rez/refresh the controller and confirm `AriadneConfig.txt` carries the new `gSceneURL`.
- [ ] **Step 3:** Walk `chest-pain-101` node 1 -> 5; at each Scene node confirm the previous scene's objects vanish, the new scene's objects appear, and the Ariadne prims persist throughout.
- [ ] **Step 4:** Verify the console log shows the expected `load oar --merge` / `delete object id` pairs, and note any `show object` format the parser must also accept.
- [ ] **Step 5:** Commit any fixes the live run surfaced (`fix(scene): ...`).
