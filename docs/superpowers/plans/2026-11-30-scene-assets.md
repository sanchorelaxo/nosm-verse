# Scene Assets (OAR) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a "Scene" asset type whose value is an OAR filename, cap OAR size at `oarMaxMb` (default 80), expose the scene folder over HTTP, and wire it into a static editor page that reuses the legacy conditional-select behavior.

**Architecture:** A scene is the eighth asset type, region-scoped like the Horizons Holodeck, so it needs no in-world target. The stores accept it the same as a VPD type (null target); the authoring controller additionally validates, at write time, that the name references a real `.oar` or `.tgz` in `ARIADNE_OAR_DIR` and is within the `oarMaxMb` cap. A new `GET /api/authoring/scene-files` endpoint feeds a static HTML page served from the existing `static-locations`, whose asset-type selector hides all per-type field blocks except the chosen one (Scene's value field is a dropdown, not free text). The in-world OAR load/save region module is a separate, later slice.

**Tech Stack:** Java 21, Spring Boot 3.2.0 (Spring MVC / MockMvc), the in-memory and MongoDB `MapStore` implementations, plain static HTML + vanilla JS (no build tooling exists and none is introduced), `gherkin-official` for spec validation.

**Spec:** `docs/specs/ariadne-node-editor/features/14-scene-assets.feature`

## Global Constraints

- Java 21 (`release 21` on a JDK 25 toolchain); build offline with `mvn -B -o` from `VERSE/src/ariadne4j`.
- New asset type identifier is exactly `"Scene"`; it is NOT `SLScene` and NOT `VPDScene`.
- New settings key is exactly `"oarMaxMb"`, default `"80"`, bounds inclusive `1..10240`, error text `oarMaxMb must be between 1 and 10240`.
- The scene folder is read from property `ariadne.oar.dir`, defaulting from `${ARIADNE_OAR_DIR:/home/rjodouin/Downloads/OARS}`.
- A scene asset stores a null target (like VPD); a scene is not a screen-media asset (never a member of `SCREEN_TYPES`).
- A scene's preview is the `images/<basename>.jpg` next to the archive, derived by stripping the `.oar`/`.tgz` extension; the editor renders it inline from `/scene-images/**` (a resource handler mapped to `<ariadne.oar.dir>/images/`).
- The valid-types error list, in store order, becomes `SLAnimation, SLSound, SLObject, SLNotecard, VPDText, VPDImage, VPDMedia, Scene`.
- The static editor page is served from `VERSE/src/ariadne/server/` (the configured `static-locations`), at `/ariadne/asset-editor.html`.
- No new frontend tooling or dependency; no fork of OLab4 site/designer.
- All routes remain unauthenticated, exactly as the current node/link/asset authoring routes are.

## Review Focus

- **A scene filename that is not an exact `.oar` name** (whitespace, path separators, `..`): write-time validation must require an exact match against the listed files, so a crafted value cannot name an arbitrary path on disk. Pinned by Task 5's `a_scene_must_name_a_file_in_the_scene_folder` test (rejects `nowhere.oar`).
- **A scene exactly at the cap boundary** (size equal to `oarMaxMb * 1048576`): must be allowed, not refused by an off-by-one. Pinned by the SceneFiles `allowed` computation using `<=` and a Task 5 test with a file exactly at the cap.
- **An empty or unreadable scene folder** must yield an empty list, not a 500: the picker shows "no scenes" instead of breaking. Pinned by a Task 4 test pointing `ariadne.oar.dir` at a missing directory.
- **The valid-types error string grows by one** and every existing consumer (the unknown-type test and the feature-05 Background) must agree, or the spec and the code contradict each other. Pinned by Task 1 updating `AssetAuthoringControllerTest` and Task 7 updating `05-ariadne-assets.feature`.
- **A scene over the cap must be unselectable AND unwritable** (picker filter and write guard both enforced), so the cap is a real boundary, not a UI hint. Pinned by Task 4's `allowed` flag plus Task 5's `a_scene_over_the_cap_is_refused`.

---

### Task 1: Scene asset type in both stores

**Files:**
- Modify: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/InMemoryMapStore.java:27-35,346`
- Modify: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/MongoMapStore.java:56-60,377`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `NodeAsset`, `AuthoringException.unprocessable`, the two stores' private type constants.
- Produces: asset type `"Scene"` accepted by `addAsset`, stored with a null target; the valid-types error string now ends with `, Scene`.

- [ ] **Step 1: Write the failing test**

In `AssetAuthoringControllerTest`, add one test and update one existing assertion.

New test (mirrors `a_vpd_asset_needs_no_target_and_stores_a_null_one` at line 121):

```java
@Test void a_scene_needs_no_target_and_stores_a_null_one() throws Exception {
    givenMapWithNode("chest-pain-101");
    addAsset("chest-pain-101", 1,
            "{\"type\":\"Scene\",\"name\":\"lobby\",\"value\":\"lobby.oar\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.order", is(1)))
        .andExpect(jsonPath("$.target", nullValue()));
}
```

Update the unknown-type assertion at lines 101-102 to append the Scene type:

```java
.andExpect(jsonPath("$.error", containsString(
        "SLAnimation, SLSound, SLObject, SLNotecard, VPDText, VPDImage, VPDMedia, Scene")));
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: FAIL. `a_scene_needs_no_target_and_stores_a_null_one` returns 422 "an SL asset needs a target"; the unknown-type assertion expects a string that no longer matches (...`VPDMedia` without `, Scene`).

- [ ] **Step 3: Add `Scene` to both stores**

In `InMemoryMapStore` (and the mirrored block in `MongoMapStore`):

1. Add a constant just above `ASSET_TYPES`:
   `private static final String SCENE_TYPE = "Scene";`
2. Append `SCENE_TYPE` to the `ASSET_TYPES` list (after `"VPDMedia"`).
3. Change the no-target branch `if (VPD_TYPES.contains(type))` to `if (VPD_TYPES.contains(type) || SCENE_TYPE.equals(type))`, and update the comment to say a scene loads on the region so it needs no in-world object.

Do not touch `SCREEN_TYPES`; a scene is never screen media.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: PASS (all asset tests, including the two changed above).

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/InMemoryMapStore.java \
        VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/MongoMapStore.java \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetAuthoringControllerTest.java
git commit -m "feat(authoring): accept Scene as an eighth asset type with no target"
```

---

### Task 2: The `oarMaxMb` setting

**Files:**
- Modify: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/settings/SettingsDefaults.java:35`
- Modify: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/settings/SettingsRules.java`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/settings/SettingsRulesTest.java`, `.../SettingsDefaultsTest.java`, `.../SettingsControllerTest.java`

**Interfaces:**
- Consumes: `InstanceSettings.intValue`, `SettingsRules.errorFor`.
- Produces: key `"oarMaxMb"` default `"80"`, `SettingsRules.errorFor("oarMaxMb", v)` returns empty for `1..10240` else `oarMaxMb must be between 1 and 10240`; `SettingsDefaults.values()` gains an eighteenth key, last in order.

- [ ] **Step 1: Write the failing tests**

`SettingsRulesTest` (mirror `the_dwell_time_is_an_integer_inside_its_range`):

```java
@Test void the_oar_cap_is_an_integer_inside_its_range() {
    assertThat(SettingsRules.errorFor("oarMaxMb", "5")).isEmpty();
    assertThat(SettingsRules.errorFor("oarMaxMb", "1")).isEmpty();
    assertThat(SettingsRules.errorFor("oarMaxMb", "10240")).isEmpty();
    assertThat(SettingsRules.errorFor("oarMaxMb", "0"))
        .hasValue("oarMaxMb must be between 1 and 10240");
    assertThat(SettingsRules.errorFor("oarMaxMb", "abc"))
        .hasValue("oarMaxMb must be between 1 and 10240");
}
```

`SettingsDefaultsTest`: change `the_whitelist_is_seventeen_keys_in_a_stable_order` to `the_whitelist_is_eighteen_keys_in_a_stable_order`, assert `hasSize(18)` and add `"oarMaxMb"` last in the `containsExactly` list. Add `assertThat(s.intValue("oarMaxMb", 5)).isEqualTo(5);` to `the_five_render_keys_carry_their_defaults` (rename the method to `the_render_and_scene_keys_carry_their_defaults`).

`SettingsControllerTest`: add a round-trip test:

```java
@Test void the_oar_cap_is_written_and_read_back() throws Exception {
    mvc.perform(put("/api/settings/oarMaxMb").param("value", "10"))
       .andExpect(status().isOk())
       .andExpect(content().string(containsString("<setting name=\"oarMaxMb\" value=\"10\" />")));
    mvc.perform(get("/api/settings"))
       .andExpect(content().string(containsString("<setting name=\"oarMaxMb\" value=\"10\" />")));
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn -B -o -Dtest=SettingsRulesTest,SettingsDefaultsTest,SettingsControllerTest test`
Expected: FAIL (unknown key/rule, wrong size 17 vs 18).

- [ ] **Step 3: Implement the default and the rule**

In `SettingsDefaults.values()`, add `m.put("oarMaxMb", "80");` after the `mediaBaseUrl` line, and update the class javadoc to mention the scene cap key. `SettingsXmlWriter` already emits every default key, so no change there.

In `SettingsRules`, add constant `private static final String OAR_CAP = "oarMaxMb must be between 1 and 10240";`, add `case "oarMaxMb": return oarCap(value);` to the switch, and mirror `seconds` as:

```java
private static Optional<String> oarCap(String value) {
    if (value != null) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed >= 1 && parsed <= 10240) {
                return Optional.empty();
            }
        } catch (NumberFormatException ignored) {
            // falls through to the refusal below
        }
    }
    return Optional.of(OAR_CAP);
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn -B -o -Dtest=SettingsRulesTest,SettingsDefaultsTest,SettingsControllerTest test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/settings/ \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/settings/
git commit -m "feat(settings): add the oarMaxMb scene cap (default 80)"
```

---

### Task 3: The SceneFiles component

**Files:**
- Create: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/SceneFiles.java`
- Modify: `VERSE/src/ariadne4j/src/main/resources/application.yml`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/SceneFilesTest.java`

**Interfaces:**
- Consumes: the `ariadne.oar.dir` property.
- Produces: `List<SceneFile> SceneFiles.list()`, with `record SceneFile(String name, long sizeBytes, String preview)`; lists top-level regular `*.oar` and `*.tgz` files sorted by name; `preview` is the `images/<basename>.jpg` filename, or `null` when that image is absent; an unreadable or missing directory yields an empty list.

- [ ] **Step 1: Add the property**

In `application.yml`, under the `ariadne:` block, add `oar.dir: ${ARIADNE_OAR_DIR:/home/rjodouin/Downloads/OARS}`.

- [ ] **Step 2: Write the failing test**

`SceneFilesTest` is a plain JUnit test (no Spring): build a `SceneFiles` with a temp dir, write `b.oar` (2048 bytes) and `a.oar` (10 bytes) plus `notes.txt` and a subdirectory containing another `.oar`, then assert `list()` returns exactly `a.oar`, `b.oar` in name order with the right `sizeBytes`, and that a `SceneFiles` pointed at a nonexistent path returns an empty list.

- [ ] **Step 3: Implement `SceneFiles`

```java
@Component
public class SceneFiles {
    public record SceneFile(String name, long sizeBytes, String preview) {}

    private final Path dir;

    public SceneFiles(@Value("${ariadne.oar.dir}") String oarDir) {
        this.dir = Path.of(oarDir);
    }

    public List<SceneFile> list() {
        // Files.list the dir; keep regular files whose name ends in ".oar" or
        // ".tgz"; map to SceneFile(name, size, previewJpg(name)); sort by name;
        // return empty on a missing or unreadable directory (IOException -> empty).
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -B -o -Dtest=SceneFilesTest test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/SceneFiles.java \
        VERSE/src/ariadne4j/src/main/resources/application.yml \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/SceneFilesTest.java
git commit -m "feat(authoring): list .oar scene files from ariadne.oar.dir"
```

---

### Task 4: The scene-files endpoint

**Files:**
- Create: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/SceneFilesController.java`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/SceneFilesControllerTest.java`

**Interfaces:**
- Consumes: `SceneFiles.list()` (Task 3) and `SettingsStore` (the bean behind `InstanceSettings`).
- Produces: `GET /api/authoring/scene-files` returning `200` JSON shaped `SceneFilesView(int maxMb, List<SceneFileView> files)` with `record SceneFileView(String name, long sizeBytes, boolean allowed, String preview)`, where `allowed = sizeBytes <= maxMb * 1_048_576L` and `maxMb` is read via `settings.intValue("oarMaxMb", 80)`.

- [ ] **Step 1: Write the failing test**

A `@SpringBootTest(properties = {"ariadne.oar.dir=target/test-oar", "ariadne.settings.file=target/test-settings.json"})` test whose `@BeforeEach` seeds the settings fixture and writes `target/test-oar/lobby.oar` (1048576 bytes) and `target/test-oar/big.oar` (6291456 bytes). GET `/api/authoring/scene-files`, assert `maxMb` is `80`, `lobby.tgz` has `allowed == true` and a `preview`, `big.tgz` has `allowed == true`, and a sparse `huge.tgz` (84 MB) has `allowed == false`. A second test points `ariadne.oar.dir` at `target/no-such-dir` and asserts an empty `files` array (still 200). The settings fixture has no `oarMaxMb`, so the default 80 applies.

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -B -o -Dtest=SceneFilesControllerTest test`
Expected: FAIL (404, no controller).

- [ ] **Step 3: Implement `SceneFilesController`**

`@RestController @RequestMapping("/api/authoring/scene-files")`; constructor takes `SceneFiles` and `SettingsStore`. The `@GetMapping` returns `new SceneFilesView(maxMb, files)` where `files` maps each `SceneFile` to `SceneFileView(name, sizeBytes, sizeBytes <= maxMb * 1_048_576L)`.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -B -o -Dtest=SceneFilesControllerTest test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/SceneFilesController.java \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/SceneFilesControllerTest.java
git commit -m "feat(authoring): scene-files endpoint filtered by the oarMaxMb cap"
```

---

### Task 5: Enforce the cap at asset write time

**Files:**
- Modify: `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/AssetController.java`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `SceneFiles` (Task 3) and `SettingsStore` (for `oarMaxMb`); `MapStore.addAsset`.
- Produces: on `POST .../assets` with `type == "Scene"`, a value not matching any listed file is refused with `scene file <value> is not in the scene folder`, and a listed file over the cap is refused with `scene <value> exceeds the <maxMb> MB cap`; both are 422.

- [ ] **Step 1: Write the failing tests**

Extend `AssetAuthoringControllerTest`:

1. Add `"ariadne.oar.dir=target/test-oar"` to the `@SpringBootTest` properties.
2. In `@BeforeEach`, after seeding the settings file, create `target/test-oar/lobby.oar` (1048576 bytes), `target/test-oar/big.oar` (6291456 bytes) and `target/test-oar/limit.oar` (5242880 bytes, exactly 5 MB).
3. Add two tests:

```java
@Test void a_scene_must_name_a_file_in_the_scene_folder() throws Exception {
    givenMapWithNode("chest-pain-101");
    addAsset("chest-pain-101", 1,
            "{\"type\":\"Scene\",\"name\":\"ghost\",\"value\":\"nowhere.oar\"}")
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.error", containsString("scene file nowhere.oar is not in the scene folder")));
}

@Test void a_scene_over_the_cap_is_refused() throws Exception {
    givenMapWithNode("chest-pain-101");
    addAsset("chest-pain-101", 1,
            "{\"type\":\"Scene\",\"name\":\"big\",\"value\":\"big.oar\"}")
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.error", containsString("scene big.oar exceeds the 5 MB cap")));
}
```

Add a third test asserting `limit.oar` (exactly 5 MB) is accepted with 201, pinning the `<=` boundary.

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: FAIL (the two refusals currently return 201).

- [ ] **Step 3: Inject the dependencies and validate**

In `AssetController`: add `SceneFiles` and `SettingsStore` to the constructor. In `create`, before calling `store.addAsset`, when `"Scene".equals(body.type())`:

1. Look up the `SceneFile` whose `name()` equals `body.value()` among `sceneFiles.list()`; if absent, throw `AuthoringException.unprocessable("scene file " + body.value() + " is not in the scene folder")`.
2. Read `int maxMb = settings.load().intValue("oarMaxMb", 80)`; if `file.sizeBytes() > maxMb * 1_048_576L`, throw `AuthoringException.unprocessable("scene " + body.value() + " exceeds the " + maxMb + " MB cap")`.

The existing Task 1 scene test stays green because `lobby.oar` is now present in the fixture and under the cap.

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/authoring/AssetController.java \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetAuthoringControllerTest.java
git commit -m "feat(authoring): refuse scene assets outside the folder or over the cap"
```

---

### Task 6: The static editor page with the conditional select

**Files:**
- Create: `VERSE/src/ariadne/server/asset-editor.html`
- Test: `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetEditorPageTest.java`

**Interfaces:**
- Consumes (existing HTTP): `GET /api/authoring/maps`, `GET /api/authoring/maps/{slug}/nodes`, `GET/POST/DELETE /api/authoring/maps/{slug}/nodes/{id}/assets`, and `GET /api/authoring/scene-files` (Task 4).
- Produces: `GET /asset-editor.html` returns the page (served from `static-locations`).

- [ ] **Step 1: Write the failing smoke test**

`AssetEditorPageTest` is a `@SpringBootTest` MockMvc test that performs `get("/asset-editor.html")` and asserts `status().isOk()`, and that the content contains: an `option value="Scene"` inside the asset-type select, each of the seven legacy `option value="..."` entries, the string `/api/authoring/scene-files`, and the element ids `assetType` and `sceneValue`.

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -B -o -Dtest=AssetEditorPageTest test`
Expected: FAIL (404, page missing).

- [ ] **Step 3: Write the page

A single self-contained `asset-editor.html` with inline CSS/JS:

1. A map `<select>` fed from `GET /api/authoring/maps`; on change, populate a node `<select>` from `GET /api/authoring/maps/{slug}/nodes`.
2. On node change, render the node's assets from `GET .../assets`, each with a delete button calling `DELETE .../assets/{id}`.
3. An "add asset" form: an asset-type `<select id="assetType">` listing, in order, `SLAnimation`, `SLSound`, `SLObject`, `SLNotecard`, `VPDText`, `VPDImage`, `VPDMedia`, `Scene`. On change, hide every field block and reveal only the chosen type's block (the legacy `readXMLEdit.js`/`assetEdit.html` conditional-select pattern): SL types show name/value/target; VPD types show name/value only; Scene shows name and a `<select id="sceneValue">` populated from `GET /api/authoring/scene-files`, each option labeled `name (size)`, disabled when `allowed` is false.
4. Submit posts to `POST .../assets` with `target` omitted for Scene (and VPD), then re-renders the list.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -B -o -Dtest=AssetEditorPageTest test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add VERSE/src/ariadne/server/asset-editor.html \
        VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetEditorPageTest.java
git commit -m "feat(editor): static asset editor with the conditional type select"
```

---

### Task 7: Reconcile the spec and index

**Files:**
- Modify: `docs/specs/ariadne-node-editor/features/05-ariadne-assets.feature`
- Modify: `docs/specs/ariadne-node-editor/README.md`

- [ ] **Step 1: Add Scene to the asset-type baseline**

In `05-ariadne-assets.feature`, append `|  Scene       | Scene  |` to the Background assetTypes data table, so the canonical model lists eight types.

- [ ] **Step 2: Update the README index and decisions**

In `README.md`, add `14-scene-assets.feature` to the feature index (section 10) and add one decision entry (D8) stating: scene is an eighth region-scoped asset type (value = OAR filename, no target), capped by `oarMaxMb` (default 80, bounds 1..10240), backed by `ARIADNE_OAR_DIR`; in-world load/save is deferred to a separate slice.

- [ ] **Step 3: Validate**

Run: `cd docs/specs/ariadne-node-editor && (python3 -c "import gherkin" 2>/dev/null && python3 scripts/validate-features.py) || (/tmp/gv/bin/python scripts/validate-features.py)`
Expected: exit 0, `problems=0`, feature 05 still valid.

- [ ] **Step 4: Run the full suite**

Run: `mvn -B -o test` from `VERSE/src/ariadne4j`
Expected: all tests pass.

- [ ] **Step 5: Commit**

```bash
git add docs/specs/ariadne-node-editor/
git commit -m "docs(spec): reconcile scene assets across feature 05 and the README"
```

---

## Execution Handoff

Tasks depend tightly on shared interfaces (`SceneFiles` feeds Tasks 4 and 5; `SettingsStore`/`oarMaxMb` feeds 4 and 5; the endpoint feeds 6). Six small tasks plus one doc task, all in one module with unused routes to match, building offline. A shipped mistake would surface only at the (deferred) in-world slice, so the write-time cap guard and the boundary tests carry the correctness weight.
