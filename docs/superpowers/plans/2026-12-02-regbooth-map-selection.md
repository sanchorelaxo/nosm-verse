# Regbooth Per-Learner Map Selection Implementation Plan

**Goal:** Let a learner touch the registration booth, pick which published map
they will run from a paginated list, and have that choice remembered on their
bracelet so it survives region reloads and so different learners run different
scenarios. The in-world controller then serves every node of that run from the
chosen map instead of the global "current" map.

**Current state:** The booth (`regbooth.lsl`) only registers a user and hands
out the bracelet. The controller (`controller.lsl`) serves every node from the
legacy `/api/node/{id}` route, which resolves the single server-side "current"
map. The bracelet (`bracelet.lsl`) already persists the session as the line
`A1|<ssid>|<node>|<user>` and answers/pushes it over channel `-687687`.

**Per-learner decision (already made with the user):** the choice is remembered
on the bracelet, not on the kiosk or the server. The bracelet line gains a 4th
field, the map slug: `A1|<ssid>|<node>|<user>|<slug>`. Because the bracelet is a
pass-through that stores and returns the whole line verbatim, it needs no change.

## Chosen mechanism (why this shape)

The map slug rides in the session line as field 4. The booth delivers the choice
to the controller over the pivote channel `687686` (already listened to in the
controller's `active` state, the same channel the bracelet uses for `option=`),
as a new `map=<slug>` command. The controller holds it in one global `gMapSlug`
and, when it next fetches a node, uses the scoped route
`/api/map/<slug>/node/<id>` in place of the legacy `/api/node/<id>`. On the next
`persistState()` the slug is written into the prim description and pushed to the
bracelet (`BW|`), so from then on the bracelet is the durable per-learner store:
a later `BQ|`/`BS|` handshake re-adopts the slug even if the controller's own
global was overwritten by another learner in the meantime.

**Known limitation (single-active learner):** the controller already serves one
learner at a time (`gUserKey`, `gSSID`, one prim description). The booth's
`map=` command sets one global slug, so the *initial* choice is only durable once
the bracelet has received it via the first `persistState()`. Between "picked at
the booth" and "touched the controller", a second learner picking a map would
overwrite the first's pending choice. This matches the existing one-user-at-a-time
model; true concurrent multi-learner routing is out of scope.

## Global constraints

- `controller.lsl`, `bracelet.lsl`, `regbooth.lsl` stay ASCII-only; verify after
  each edit.
- Build/test offline: `mvn -B -o test` from `VERSE/src/ariadne4j`; suite must stay
  green (baseline 273 tests + new).
- One instance only, port 8080. The in-world scripts are hand-pasted by the
  operator; the OAR copy may lag the disk file.
- Backend endpoints and their tests are real (TDD: red then green), no mocks.

## Slices

### Slice 1 — Backend: list the published maps

- New runtime record `PublishedMap(String slug, String name)`.
- `NodeLibrary` gains `List<PublishedMap> publishedMaps()`.
- `AriadneNodeLibrary.publishedMaps()`: `store.maps()` filtered to `PUBLISHED`,
  mapped to `(slug, name)`, sorted by name (case-insensitive) then slug.
- `JsonNodeLibrary.publishedMaps()` + `MapCatalog.slugs()`: slug used as name
  (the JSON catalog has no display names), sorted by slug.
- `NodeContractController` gains `GET /api/maps` producing JSON.
- Test (TDD): `MapSelectionControllerTest` over the in-memory store asserts
  published maps come back with names, DRAFT maps are excluded, and the list is
  name-ordered.

### Slice 2 — Controller carries and uses the slug

- `controller.lsl`: add `string gMapSlug = "";`.
- `readState()`: accept a 3-field or 4-field line, always return
  `[ssid, node, user, slug]` (slug empty for legacy 3-field lines).
- `resumeState()`: read the slug into `gMapSlug`; fetch the node via the helper.
- `persistState()`: write the 4-field line including the slug.
- New helper `nodeURL(string node)`: scoped URL when `gMapSlug` is set, legacy
  `cTestURL + node` otherwise.
- `option_start()` and the `node=` advance path use `nodeURL(...)`.
- `listen`: handle `map=<slug>` before the generic `gUserKey = id` line (set
  `gMapSlug`, do not clobber `gUserKey`).

### Slice 3 — Booth: paginated picker and delivery

- `regbooth.lsl`: on touch (quickPlay path), `GET /api/maps`, parse
  `[{slug,name}, ...]` into a strided list, and present an `llDialog` page (map
  buttons + `next`/`prev`). On a map pick, `llRegionSay(687686, "map="+slug)`
  and hand out the bracelet as today.
- Pagination: fixed page size (e.g. 9), `next`/`prev` wrap or clamp; a single
  page shows no navigation buttons.

### Slice 4 — Contract tests, full suite, docs

- Extend `InWorldScriptContractTest` to pin the new source-level contracts:
  `readState` accepts a 4-field slug, `persistState` writes it, `nodeURL`
  builds a scoped route, the controller recognizes `map=`, and the booth
  fetches the map list and emits `map=` with next/prev navigation.
- Run the full suite green; ASCII-check the edited `.lsl` files; update the
  feature docs to describe map selection.

## Review focus

- A legacy 3-field `A1|` line must still parse (empty slug), so an already-worn
  bracelet is not bricked by the upgrade.
- The `map=` branch in the controller's `listen` must run before `gUserKey = id`,
  or the booth's key is recorded as the learner and the touch auth breaks.
- The scoped route must keep the same query params (`sessionId`, and `owner` on
  the advance path) as the legacy route so sessions and analytics are unaffected.
