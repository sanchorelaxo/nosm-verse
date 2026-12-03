# Asset type taxonomy from the corpus - Implementation Plan

Implements `docs/superpowers/specs/2026-12-03-asset-type-taxonomy-design.md`:
the editor's asset types stop being four hand-kept lists and start deriving
from one rule over the asset corpus, for the `assetType` select and the 3D
legend alike.

## Goal

Adding an `SL*` or `VPD*` folder under the assets dir makes the type appear in
the picker and in the legend with no code change; a type the picker offers is
never refused by the authoring API.

## Global Constraints

- Java 21 (`release 21` on JDK 25), build offline: `cd VERSE/src/ariadne4j && mvn -B -o`
  (server on :8080 must be stopped before a full build only if it holds the jar;
  tests run against the in-memory store and never a socket).
- Never run a parallel Ariadne instance and never change the port: one instance,
  :8080, `ARIADNE_STORE=mongo`.
- The page and the tree live in `VERSE/src/ariadne/server/`, served from
  `static-locations` at `/ariadne/asset-editor.html`, `/ariadne/tree3d.js`. All
  routes are unauthenticated. No new frontend dependency and no CDN: the page
  reaches nothing at runtime (a test asserts `cdn.` never appears).
- The single rule lives in ONE place, `AssetTypeRules` (new). `AssetLibrary` and
  both map stores consult it; no other file may restate the prefix rule.
- Corpus order pinned: folder types sorted case-insensitively, then `VPDText`,
  then `Scene`, then `Bundle`.
- The stores must NOT read the filesystem: they accept the rule, which is a
  superset of any corpus scan, so every listed type is accepted and no authoring
  test needs a folder fixture.
- TDD: each task writes the failing test first, then the change. Real code, no
  mocks of the thing under test.
- Docs move with code in the same change: `README.md` and the feature specs.

## Review Focus

- The rule is defined once; a grep for `"SL"`-prefix checks in
  `src/main/java/.../authoring/` finds them only in `AssetTypeRules`.
- `_inbox`, `OARS`, `IARS` and loose files are excluded by the rule, not by an
  exclusion list.
- The select and the legend read the same endpoint; no option or legend row is
  hardcoded in the page or the tree.
- Colors: `Scene` and `Bundle` are pinned; every other type's color is a pure
  function of its name, so reordering or adding a type never recolors another.
- Nothing is invented client-side when the endpoint fails.

---

## Task 1 - The rule, in one place (Java)

Step 1. RED. Add
`VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/authoring/AssetTypeRulesTest.java`:
a folder type is `SL*`/`VPD*` (`SLAnimation`, `SLTexture`, `VPDImage`,
`VPDVideo` yes; `OARS`, `IARS`, `_inbox`, `Scene`, `NotAType`, `slObject`, `SL`,
`Video`, `""`, `null` no); `isAssetType` adds exactly `VPDText`, `Scene`,
`Bundle`; `needsTarget` is false for `VPD*`, `Scene`, `Bundle` and true for
`SL*`; `isScreenType` is true only for `VPDImage` and `VPDMedia`.
Run: `mvn -B -o -Dtest=AssetTypeRulesTest test` -> compile failure (class absent).

Step 2. GREEN. Add
`src/main/java/com/nosm/elearning/ariadne/authoring/AssetTypeRules.java`: a final
class with a private constructor, exposing
`SCENE="Scene"`, `BUNDLE="Bundle"`, `VPD_TEXT="VPDText"`,
`FOLDERLESS=List.of(VPD_TEXT, SCENE, BUNDLE)`,
`boolean isFolderType(String)` (non-blank, startsWith `SL` or `VPD`),
`boolean isAssetType(String)` (`isFolderType` or in `FOLDERLESS`),
`boolean needsTarget(String)` (not `VPD*`, not `Scene`, not `Bundle`),
`boolean isScreenType(String)` (`VPDImage`/`VPDMedia`),
`String familyOf(String)` (`SL`/`VPD`/`scene`/`bundle`),
`String validTypes()` -> `"the SL* and VPD* library folders, plus VPDText, Scene and Bundle"`.
Run the test -> green. Commit: `feat(ariadne): add one AssetTypeRules for the corpus type rule`.

## Task 2 - AssetLibrary scans by the rule (Java)

Step 1. RED, `AssetLibraryTest`:
- `_inbox` case flips: `library.list("_inbox")` is empty and
  `library.list("_inbox/../SLObject")` style escaping still for `find`.
- new `types_lists_the_prefix_folders_then_the_folder_less_three()`: temp corpus
  with `SLAnimation/`, `SLTexture/`, `VPDImage/`, `OARS/`, `IARS/`, `_inbox/`,
  `notes.txt` -> `types()` names are exactly
  `[SLAnimation, SLTexture, VPDImage, VPDText, Scene, Bundle]`, `hasFolder` is
  true/false accordingly, families `SL, SL, VPD, VPD, scene, bundle`.
- new `a_corpus_with_no_prefix_folders_lists_only_the_folder_less_three()`.
- `image("OARS", "x")` is empty (guard follows the rule).
Run -> failures.

Step 2. GREEN, `AssetLibrary`:
- delete `TYPES`; guards use `AssetTypeRules.isFolderType(type)`.
- add `public List<TypeInfo> types()` with
  `public record TypeInfo(String name, boolean hasFolder, String family)`;
  folder types come from `readEntries(Path.of(root()))` filtered by
  `isDirectory && isFolderType(name)`, sorted case-insensitively, then
  `VPDText`, `Scene`, `Bundle`. A missing corpus dir yields just the three.
- the scan filter for `list`/`image` is `AssetTypeRules.isFolderType`, so
  `_inbox` is no longer listable.
Run `mvn -B -o -Dtest=AssetLibraryTest test` -> green. Commit.

## Task 3 - The endpoint (Java)

Step 1. RED, `AssetLibraryControllerTest` (seeds `target/test-assets`):
new `the_type_endpoint_lists_the_corpus_types_in_order()`: `GET
/api/authoring/asset-types` -> 200, `$.length()` is 6, `$[0].name` is
`SLObject`, `$[1].name` is `SLTexture`, `$[2].name` is `VPDText`,
`$[3].name` is `Scene`, `$[4].name` is `Bundle`... (exact list per the seeded
fixture; assert the full `name` array with `contains(...)`, plus
`$[0].hasFolder=true` and `$[2].hasFolder=false`).
Run -> 404.

Step 2. GREEN, `AssetLibraryController`: add
`@GetMapping("/asset-types") public List<AssetLibrary.TypeInfo> types()` ->
`library.types()`. Run -> green. Commit.

## Task 4 - The stores consult the rule (Java)

Step 1. RED, `AssetAuthoringControllerTest`:
- `an_unknown_type_is_refused_listing_the_valid_types`: the body becomes a type
  that is neither `SL*`/`VPD*` nor folder-less, e.g. `Video`, and the message
  assertion becomes `containsString("valid types are the SL* and VPD* library folders")`.
- new `an_sl_folder_type_is_accepted()`: `POST` asset `{"type":"SLTexture",
  "name":"wall","value":"p","target":"obj-1"}` -> 201 (was a 422).
- new `a_folder_without_the_prefix_is_refused()`: `{"type":"_inbox",...}` -> 422.
Run -> 2 failures (SLTexture refused, message text) + the flipped one.

Step 2. GREEN, both stores: replace the `ASSET_TYPES` literals (and `VPD_TYPES`
where the intent is the prefix family) with `AssetTypeRules.isAssetType`,
`AssetTypeRules.needsTarget`, `AssetTypeRules.isScreenType`; keep `SCENE_TYPE`,
`BUNDLE_TYPE` and the bundle/scene branch behaviour identical. The unknown-type
error becomes
`"unknown asset type " + type + "; valid types are " + AssetTypeRules.validTypes()`.
Run `mvn -B -o -Dtest='AssetAuthoringControllerTest,InMemoryMapStoreTest,MapValidatorTest,TextImagePublisherTest,AriadneNodeLibraryTest' test` -> green.
Commit.

## Task 5 - The select fetches the list (page)

Step 1. RED, `AssetEditorPageTest`: the selector test drops the nine
`option value=` assertions and instead asserts the page contains
`/api/authoring/asset-types`, `id="assetType"`, and `${type.name}` (the
template that renders options); keep the `sceneValue` and scene-files assertions.
Run -> failure (`asset-types` absent).

Step 2. GREEN, `asset-editor.html`:
- the `select` keeps only `<option value="">Loading types...</option>`;
- `let assetTypes = []` and `async function loadAssetTypes()` fetching
  `base + '/api/authoring/asset-types'`, filling the select with one
  `<option value=name>name</option>` each, marking the folder-less ones
  `name + ' (no folder)'`, keeping the list for `onTypeChange`;
  on failure leave the placeholder (no invented list);
- `familyOf(type)` reads `family` from that list, and `onTypeChange` derives
  `isScene`/`isBundle`/`isSl`/`isVpd` from the family (`SL` `VPD` `scene`
  `bundle`, unknown types fall back to the `SL` lane) and calls
  `loadLibrary(isSl || isVpd ? name : '')`;
- bootstrap becomes `Promise.all([loadAssetTypes(), loadScenes(), loadBundles()]).then(onTypeChange);`.
Run `mvn -B -o -Dtest=AssetEditorPageTest test` -> green. Stub `include_str` is
forbidden; the page stays the source of truth. Commit.

## Task 6 - The legend and the satellites from the same list

Step 1. `tree3d.js`: delete `ASSET_COLORS`; add
`function assetColor(type)` returning a pinned hex for `Scene` (keep `0x74c0fc`)
and `Bundle` (new, distinct), else a hex from
`new THREE.Color().setHSL(hashHue(type) / 360, 0.62, 0.58).getHex()` with
`hashHue` a small pure hash of the name; keep `ASSET_FALLBACK` for a type the
load never delivered. `buildLegend()` renders the static rows then one row per
`assetTypes` entry (module-level array, empty until loaded) via
`legendRow(hex(assetColor(t.name)), t.name + ' asset')`; `buildLegend()` is
called once at load and again after the fetch. The satellite color at line ~303
becomes `assetColor(asset.type)` (fallback `ASSET_FALLBACK`).
`const assetTypes = await fetchJson(api('/asset-types'))` guarded by try/catch so
a failure leaves the static legend intact.

Step 2. Verify in a real browser against the live server (Task 7), not by reading
the source. Commit.

Tweak (user, same day): a prefix folder with nothing to pick is dropped from the
list, so the selector never opens onto a blank pane and the legend never claims a
color for a type the corpus does not have. Implemented in `AssetLibrary.types()`
via `hasContents` (a subdirectory other than `images/`, or a loose file, hidden
names excluded), pinned by `AssetLibraryTest.a_prefix_folder_with_nothing_to_pick_is_not_offered`.
Folder-less types (VPDText, Scene, Bundle) are always offered.

## Task 7 - Docs, full suite, live proof

- `README.md`: the type list paragraph (`:378`) and the `_inbox` mention, plus
  the asset-type table heading (`:529`) get a wording pass naming the rule
  (`SL*`/`VPD*` folders) and the three folder-less types; note the new endpoint.
- `docs/specs/ariadne-node-editor/features/05-ariadne-assets.feature` Background
  table gains the corpus types and drops the pretence that a hand-kept list is
  the truth; `docs/specs/ariadne-node-editor/features/14-scene-assets.feature`
  checked for the same; run
  `python3 docs/specs/ariadne-node-editor/scripts/validate-features.py`.
- `mvn -B -o test` (full suite) is green.
- Live proof: restart the one instance, then in the browser open
  `http://localhost:8080/ariadne/asset-editor.html`, read the select's options
  and the legend rows, and confirm they equal the JSON from
  `curl -s localhost:8080/ariadne/api/authoring/asset-types`; attach an
  `SLTexture` asset from the picker and confirm 201, not 422. Screenshot
  `docs/screenshots/ariadne-editor.png` regenerated if the legend changed.
- Commit the docs together; report the curl JSON, the observed option list and
  the observed legend rows verbatim.

### Outcome (2026-12-03)

- Full suite `mvn -B -o test`: Tests run 354, Failures 0, Errors 0, BUILD SUCCESS.
- Validator: `files=16 scenarios=215 steps=869 problems=0`, exit 0 (was 214/866
  before the filtering scenario and the two Background rewrites).
- Live `GET /ariadne/api/authoring/asset-types` on the real corpus:
  `SLNotecard, SLObject, SLTexture, VPDText, Scene, Bundle`. Nine prefix folders
  in the corpus hold nothing (SLAnimation, SLBodypart, SLClothing, SLHud,
  SLLandmark, SLPackage, SLSound, VPDImage, VPDMedia) and are no longer offered.
- Observed select options: `SLNotecard`, `SLObject`, `SLTexture`,
  `VPDText (no folder)`, `Scene (no folder)`, `Bundle (no folder)`.
- Observed legend rows: `SLNotecard asset`, `SLObject asset`, `SLTexture asset`,
  `VPDText asset`, `Scene asset`, `Bundle asset`, under the node and link rows.
- Live attach: `POST /ariadne/api/authoring/maps/nclex-post-op-hip-replacement-calf-pain/nodes/1/assets`
  with `{"type":"SLTexture", ...}` returned 201; the probe asset was deleted
  again (200) and the node lists zero assets.
- `docs/screenshots/ariadne-editor.png` regenerated (the old one still carried
  the eight-row hand-kept legend).

### Follow-up (2026-12-03, same day)

- The picker annotates nothing: `opt.textContent = t.name`, so `VPDText`,
  `Scene` and `Bundle` read as ordinary choices. `hasFolder` stays in the
  endpoint payload but the page no longer consults it.
- The orbiting sphere shows the asset, not its type. A Bundle and an unnamed
  Scene store `name` empty, so the old `asset.name || asset.type` printed the
  bare type. `assetLabel(asset)` in `tree3d.js` now reads name, else the file
  stem of `value`, else the type, and both the sprite and the tooltip use it.
- Tests: `the_type_selector_shows_the_plain_type_name` and
  `a_satellite_is_labelled_with_the_asset_name_not_its_type` in
  `AssetEditorPageTest` (RED 2 failures, GREEN 8/8); full suite 356 run, 0
  failures.
- Live: the served page carries no `(no folder)`; on `chest-pain-101`, where the
  stored Scene has an empty name, `window.ariadneTree3d.projectFirst('asset').label`
  is `OAR-BlankSim(1X1)`, not `Scene`.
