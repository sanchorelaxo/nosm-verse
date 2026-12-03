# Asset type taxonomy from the corpus - Design Note

Decision record for the asset-type-list slice: make the editor's asset types
derive from the asset corpus folders instead of four hand-kept lists that have
already drifted apart.

## Intent

The editor names its asset types in four places that disagree today:

| place | list | wrong |
| --- | --- | --- |
| `asset-editor.html:433` asset `select` | 7 legacy + Scene + Bundle | offers VPDText, no folder for it |
| `tree3d.js:22` `ASSET_COLORS` (3D legend + satellites) | 7 legacy + Scene | missing Bundle, so no legend row and no color |
| `AssetLibrary.java:35` `TYPES` (library folders) | 10 SL + 2 VPD + `_inbox` | not reachable from the picker |
| `MongoMapStore.java:62` / `InMemoryMapStore.java:34` validation | 7 legacy + Scene + Bundle | refuses the ten SL folders the library serves |

The fix makes the asset corpus the single source: adding an `SL*` or `VPD*`
directory under the assets dir makes the type appear in the legend and in the
picker with no code change.

## Decisions

1. **The rule.** A library type is any subdirectory of the assets dir whose name
   starts with `SL` or `VPD`. That rule alone excludes `OARS`, `IARS`, `_inbox`
   and the loose `.txt` files, so there is no separate exclusion list to keep.
   Against the operator corpus it yields twelve folders: SLAnimation,
   SLBodypart, SLClothing, SLHud, SLLandmark, SLNotecard, SLObject, SLPackage,
   SLSound, SLTexture, VPDImage, VPDMedia.

2. **Folder-less types stay, and their order is fixed.** Three types have no
   folder and must not be lost: `VPDText` (runtime text to the parcel screen,
   the author types the value), `Scene` (OAR) and `Bundle` (IAR). The full list
   is folder types sorted case-insensitively, then `VPDText`, then `Scene`,
   then `Bundle`. So `Bundle` sits directly under `Scene` in the legend, as
   asked, and `VPDText` reads as the next entry after `VPDMedia`.

3. **One endpoint feeds both panes.** `GET /api/authoring/asset-types` returns
   the ordered list as `{name, hasFolder, family}` with `family` in
   `{SL, VPD, scene, bundle}`. The `select` and the legend both consume it, so
   they cannot drift. `hasFolder` lets the page skip the library fetch for
   `VPDText`/`Scene`/`Bundle` (the current page already degrades to "type the
   value by hand", this just removes a dead 400).

4. **Server validation derives from the same rule.** The rule lives in one
   place, a new `AssetTypeRules` class (prefix tests, the folder-less trio, the
   target rule, the screen pair). `AssetLibrary` applies it to the corpus when
   it scans, and the two map stores consult the same class instead of their own
   literals. The stores deliberately do not read the filesystem: they accept the
   rule, which is a superset of any corpus scan, so every type the picker offers
   is accepted and no authoring test needs a folder fixture. The target rule is
   unchanged in shape: `VPD*`, `Scene` and `Bundle` need no target, everything
   else is an SL kind and needs one. `VPDImage` + `VPDMedia` remain the mutually
   exclusive screen pair. Net effect: attaching e.g. `SLTexture` stops being a
   422, and the unknown-type message names the rule (`why` it is refused) rather
   than a stale hand-kept list.

5. **Colors are deterministic from the name.** `tree3d.js` gains one
   `assetColor(type)` used by both the legend rows and the orbiting asset
   spheres, so a type cannot be one color in the legend and another in the
   scene. `Scene` and `Bundle` are pinned to fixed hex values (Bundle gets a
   new one, distinct from the other eleven); every other type gets a stable hue
   from a small hash of its name at fixed saturation and lightness. Adding a
   folder does not recolour the existing types.

## Failure behaviour

If `/api/authoring/asset-types` fails, the legend keeps its static rows (node,
link, hidden link, preview) and adds no asset rows; the `select` keeps a single
disabled placeholder. Nothing is invented client-side, and no type list is
duplicated in the page to fall back on.

## Non-goals

- No change to how assets are stored, validated beyond the type list, or
  rendered in-world.
- No new frontend tooling or dependency: the page stays plain static HTML and
  vanilla JS under the existing `static-locations`.
- The legacy `assetEdit.html` editor is untouched.
- No settings switch for the inclusion rule or the exclusions.

## Consequences to clean up

- `AssetEditorPageTest` asserts the page source contains the nine hardcoded
  `option` values; it must instead assert the select starts as a placeholder
  and that the page fetches `/api/authoring/asset-types`.
- `AssetLibraryTest` asserts `_inbox` is listable; under the rule it is not, so
  that case flips to "a folder without the SL/VPD prefix is not a type".
- `AssetAuthoringControllerTest` pins the unknown-type message and uses
  `SLVideo` as the unknown type; under the prefix rule `SLVideo` is an accepted
  SL kind, so that case moves to a non-prefixed type (`Video`) and asserts the
  new rule wording.
- `README.md` names the type list (`:529`) and `_inbox` (`:378`); both need a
  wording pass to match the rule.
