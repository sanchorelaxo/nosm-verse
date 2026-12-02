# Bracelet State Store (Worn-Item Persistence) Implementation Plan

**Goal:** Move the current Ariadne session state (session id, node, user) from the controller prim's Description into the worn bracelet, so the state survives any `load oar` or region restart that deletes and recreates the controller. The controller consults the bracelet over a dedicated channel when it (re)appears and adopts any active session, resetting its node-traversal position to where the learner left off. The bracelet self-restores on first rez.

**Why this works:** A worn attachment is not a region scene object, so `load oar` clears and reloads the controller prim but leaves the bracelet (and its script memory) alone. Per the LSL States semantics, an object taken to inventory is frozen in its current state and resumes in that state with variable values intact; a worn object that is never derezzed keeps that memory across region changes. Durability boundaries remain `llResetScript`, an owner recompile, and a fresh never-run copy, so the session is mirrored into the bracelet's Description (the already-proven carrier) and re-seeded from it on first rez.

**Architecture:**

- A dedicated handshake channel, `-687687`, distinct from 603 (asset delivery), 0 (owner chat), 687686 (pivote), -63342 (media), 9993/-9993 (holodeck), -8787 (signup).
- The bracelet keeps a global `gState` holding the same compact `A1|<ssid>|<node>|<user>` line the controller already writes, mirrored to `llSetObjectDesc`. On `state_entry` (first rez, possibly an OAR rez) it seeds `gState` from its Description. On `BQ|<requesterKey>` it answers `BS|<state>` with `llRegionSayTo`; on `BW|<state>` it stores the state and mirrors it to Description.
- The controller registers the channel in `state active`, and `restoreOrStart()` now asks the bracelet first, then starts a short timer. A `BS|` reply within the window is adopted (written to the prim Description, then `resumeState(FALSE)` re-requests the node with `gRestoring=TRUE`). No reply falls back to the prim's own Description (`restoreFromOwnState()`), preserving the no-avatar / empty-region restore that is already proven live. `persistState()` broadcasts `BW|<state>` so the bracelet is always current.

**State format (unchanged):** `STATE_TAG="A1"`, line `A1|<ssid>|<node>|<user>`; empty bracelet state means no active session.

**Tech Stack:** LSL only, `bracelet.lsl` and `controller.lsl`, plus contract tests in `InWorldScriptContractTest.java`. No Java, DB, or asset changes.

## Global Constraints

- `controller.lsl` and `bracelet.lsl` stay ASCII-only (Latin script rule); verified after each edit.
- Build/verify offline with `mvn -B -o test` from `VERSE/src/ariadne4j`; the suite must stay green (currently 273 tests).
- One instance only, port 8080; no second JVM, no `--server.port=`.
- The in-world controller script is pasted by hand by the operator; the OAR-embedded copy may lag the disk file. The bracelet store intentionally keeps state correct even when in-world controller code is stale.

## Review Focus

- **State must outlive a reset.** A global alone dies on `llResetScript`; the Description mirror plus first-rez re-seed is what makes self-restore true, not just wearer-adjacent.
- **The dedicated channel must not collide** with 603, 0, -63342, 687686, 9993, -8787, or -687687.
- **The bracelet reply must not clobber `gUserKey`.** The `BS|` branch runs before the listener's `gUserKey = id;` line, because `id` there would be the bracelet key, not the learner.
- **Fallback must still restore with no bracelet worn.** The proven empty-region restore must keep working; the bracelet is authoritative only when it answers.

---

### Task 1: Bracelet serves and stores the session

**Files:** `VERSE/src/ariadne/lsl/bracelet.lsl`

- [x] Add `integer G_STATE_CH = -687687;` and `string gState = "";`, and a comment reserving a `state` notecard for future metadata.
- [x] Register `llListen(G_STATE_CH, "", NULL_KEY, "");` in `state_entry` (alongside 603 and 0).
- [x] Seed `gState` from `llGetObjectDesc()` on `state_entry` when it begins with `A1|`.
- [x] In `listen`, handle `G_STATE_CH`: `BQ|<key>` answers `BS|<gState>` via `llRegionSayTo`; `BW|<state>` stores and mirrors to Description.

### Task 2: Controller consults and adopts the bracelet

**Files:** `VERSE/src/ariadne/lsl/controller.lsl`

- [x] Add `gStateChannel`, `gStateWait = 2.0`, and `gBraceletSettled` globals.
- [x] Register the channel in `state active` `state_entry` (reuse `lhc`).
- [x] Rewrite `restoreOrStart()` to ask the bracelet and start the timer; move the old body to `restoreFromOwnState()`.
- [x] Add `timer()` in `state active`: on timeout with no answer, `restoreFromOwnState()`.
- [x] Handle `BS|` at the top of `listen` before `gUserKey = id;`, adopting the state and calling `resumeState(FALSE)`.
- [x] Make `persistState()` broadcast `BW|<state>` after writing Description.

### Task 3: Contract tests and full suite

**Files:** `VERSE/src/ariadne4j/src/test/java/com/nosm/elearning/ariadne/runtime/InWorldScriptContractTest.java`

- [x] Add tests pinning: bracelet listens on the channel and answers `BS|` / stores on `BW|`; controller asks on restore, adopts `BS|`, pushes `BW|` on persist, and keeps the own-state fallback.
- [x] Adjust `a_reloaded_prim_shows_a_card_even_when_nothing_was_saved` to assert the fallback helper, not the old inline body.
- [x] Run `mvn -B -o test`; full suite green; ASCII-verify both `.lsl` files.
