# Ariadne Authoring API and Storage Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the Ariadne backend from a read-only node server into the authoring API behind the editor: create and edit maps, nodes, ordered links, ordered Ariadne assets and counters; validate a map; publish it as an immutable revision; and serve the published snapshot to the in-world controller through the existing `NodeLibrary` port, with a test suite that runs in seconds without MongoDB.

**Architecture:** A new `authoring` package holds the domain records and a `MapStore` port. `InMemoryMapStore` is the single implementation used by every test and by the default dev profile, so the suite never needs MongoDB; a `MongoMapStore` implementing the same port is wired behind a property and exercised only in the manual verification task. Publishing copies the draft into an immutable revision held by the store; the runtime reads the current map's live revision. The `runtime` writer and the node/settings routes from slice 1 do not change: this slice implements their inputs behind the ports.

**Tech Stack:** Java 21 (release 21 on JDK 25), Spring Boot 3.2.0, Spring MVC, Jackson databind, JUnit 5 + AssertJ + MockMvc, Maven 3.9.12. MongoDB driver (already on the classpath) for the real store only.

**Spec:** `/home/rjodouin/Documents/git/nosm-verse/docs/specs/ariadne-node-editor/README.md` and the feature files beside it. This slice implements `02-map-authoring`, `03-node-authoring`, `04-traversal-links`, `05-ariadne-assets`, `06-counters-and-conditions`, `07-validation-and-publish`, `11-import-olab-map`. Roles and sign in (`01-editor-access`) are deferred to slice 3; every authoring endpoint in this slice is open, exactly like the slice-1 settings write endpoint, and must stay on the authoring host.

**Decisions taken before writing this plan (user, 2026-11-30):** one plan for the whole slice; auth deferred to slice 3. Recorded so no task reopens them.

## Verified starting state (read this before task 1)

Measured on 2026-11-30:

    cd /home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j
    mvn -B -o test   -> Tests run: 40, Failures: 0, ~4.3 s, no MongoDB

- The `runtime` package already ships `OptionLink(id, targetRef, label)`, `AriadneAsset(id, type, name, value, target)`, `NodeView(nodeId, label, title, content, terminal, links, assets)`, `NodeXmlWriter.toXml(NodeView, sessionId, maxOptions)` and `error(int, String)`, the `NodeLibrary` port (`publishedNode`, `currentMapSlug`, `hasMap`), `JsonNodeLibrary` over a JSON `MapCatalog`, and `NodeContractController` owning `GET /api/map/{slug}/node/{nodeId}` and `GET /api/node/{nodeId}`.
- `settings` ships `InstanceSettings`, `SettingsDefaults` (17 keys), `SettingsRules`, `SettingsStore` / `JsonFileSettingsStore`, `SettingsXmlWriter`, `SettingsController`.
- The legacy `controller/NodeController`, `service/*`, `AriadneMongoBackend` and the flat `src/*.java` files still compile and stay untouched except where a task names them.
- Slice 1 ruling still in force: an unknown settings key is 404; the node route reads `SettingsStore` per request so a settings write is visible on the next node call.

## Global Constraints

- Java release 21, Spring Boot 3.2.0. Do not bump either in this slice.
- No test may contact MongoDB, and no test may take more than a second on its own. The whole suite must finish well under 30 s.
- Production code lives under `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/`. Tests mirror it under `src/test/java`.
- Every XML response is `application/xml;charset=UTF-8` and starts with `<?xml version="1.0" encoding="UTF-8"?>`.
- Node ids are integers unique inside their map. Link ids are integers unique inside their map and are never reused, even after a delete.
- A link's display `number` is assigned by the server as 1..count at render time and is never stored. When a reorder, delete or a failing condition removes a link, the rest renumber 1..n with no gap.
- `max` comes from instance settings (`maxOptions`, default 9), never from the map. A node may hold at most `maxOptions` visible links.
- The 67 character media-page budget is measured on the URL-escaped text, `llEscapeURL(text)` truncated at index 66, exactly as `controller.lsl:859-864` does. It is not a setting.
- Node text over the budget is a hard save error (422) when `textImageMode` is `off`, and accepted when it is `auto` or `always`.
- Publishing copies the draft into an immutable revision. Editing the draft after publish never changes the served revision.
- English only in code, comments, commit messages and docs. ASCII only in file names.
- A JS/JSON slug is lowercase ASCII words joined by `-`; the slug is fixed at creation and never changes on rename.
- Authoring endpoints are unauthenticated in this slice (roles land in slice 3) and must stay reachable only from the authoring host.
- Commit after each task: `git add -A && git commit -m "<type>(authoring): <what>"`.

## Review Focus

Inputs and conditions the spec implies but no task's tests would otherwise cover, most likely first. Each one gets a test in the task named after it.

1. **Renumbering after a removal.** Reordering links, deleting one, or a condition removing one must renumber the survivors 1..n with no gap, because the prim number and the media page number both come from that list. Tasks 6 and 10 pin it.
2. **Ids that must never collide after a copy.** Duplicating a map copies nodes, links, assets and counters with fresh ids that must not collide with the source or with each other, and a deleted link id must not come back. The copy also carries the map's counters and every node effect (remapped to the fresh node ids), so each copied link condition still resolves against the copy instead of dangling. Tasks 2, 6 and 7 pin it.
3. **Escaped length, not raw length.** The budget is measured on the URL-escaped text, so a 40 character string full of spaces or `&` can exceed 67. Task 4 pins the counter both ways.
4. **Editing a live map.** A draft edit after publish must leave the served revision unchanged, and republishing must mint a new revision. Task 12 pins it.
5. **A concurrent save.** Two authors on the same node must not silently lose one edit; the second save is a 409 that names the stale revision. Task 4 pins it.
6. **An import that half applies.** An unparseable file must create nothing and report the line and column; an over-large export must be refused before anything is written. Task 15 pins it.

---

## File Structure

    src/main/java/com/nosm/elearning/ariadne/
      authoring/
        MapStatus.java            enum DRAFT, PUBLISHED, ARCHIVED
        NodeType.java             enum START, MIDDLE, END
        ConditionOp.java          enum EQ, NE, LT, LTE, GT, GTE
        Condition.java            record (counter, op, value)
        AuthoringMap.java         record: id, slug, name, summary, startNodeId, status, revision, current, createdBy, createdAt, updatedAt
        MapNode.java              record: id, mapId, title, text, type, x, y, visitOnce, updatedAt, revision
        MapLink.java              record: id, mapId, fromNodeId, toNodeId, label, order, hidden, condition, score, recordsAnswer
        NodeAsset.java            record: id, nodeId, type, name, value, target, order
        Counter.java              record: mapId, name, startValue, visible, outOf
        NodeCounterEffect.java    record (nodeId, counter, delta)
        ValidationError.java      record (code, nodeId, message)
        MapStore.java             port: the whole authoring and publish surface
        InMemoryMapStore.java     MapStore over in-memory state, the test and dev implementation
        MongoMapStore.java        MapStore over MongoDB, wired only when ariadne.store=mongo
        StoreConfiguration.java   the one MapStore bean, chosen by ariadne.store
        Slug.java                 name -> slug, and slug collision suffixes
        LslUrlEscape.java         mirrors llEscapeURL; escapedLength(String); fits67(String)
        MapValidator.java         pure: a map -> List<ValidationError>
        MapService.java           authoring use cases over MapStore + validators
        AriadneNodeLibrary.java   NodeLibrary over MapStore (published revision); replaces JsonNodeLibrary as the bean
        MapController.java        /api/authoring/maps CRUD, start node, duplicate, archive
        NodeController.java       (authoring) /api/authoring/maps/{slug}/nodes CRUD, move, visit_once
        LinkController.java       /api/authoring/maps/{slug}/nodes/{id}/links CRUD, reorder
        AssetController.java      /api/authoring/maps/{slug}/nodes/{id}/assets CRUD, reorder
        CounterController.java    /api/authoring/maps/{slug}/counters, node effects, link conditions
        PublishController.java    /api/authoring/maps/{slug}/validate, /publish, /rollback, /unpublish
        CurrentMapController.java /api/authoring/current (set the current map)
        ImportController.java     /api/authoring/import
        OLabImporter.java         OLab JSON and legacy labyrinth XML -> a new draft map
        ImportReport.java         record (created map id, node count, link count, unsupported list)
      runtime/                    (unchanged files, plus)
        NodeLibrary.java          gains nothing; AriadneNodeLibrary implements it
    src/main/resources/
      application.yml             two new keys: ariadne.store (default inmemory), ariadne.mongo.uri
    src/test/java/com/nosm/elearning/ariadne/
      authoring/SlugTest.java
      authoring/LslUrlEscapeTest.java
      authoring/InMemoryMapStoreTest.java
      authoring/MapAuthoringControllerTest.java
      authoring/NodeAuthoringControllerTest.java
      authoring/LinkAuthoringControllerTest.java
      authoring/AssetAuthoringControllerTest.java
      authoring/CounterAndConditionControllerTest.java
      authoring/MapValidatorTest.java
      authoring/PublishControllerTest.java
      authoring/CurrentMapControllerTest.java
      authoring/ImportControllerTest.java
      authoring/AriadneNodeLibraryTest.java
      resources/olab4-export-test.json, labyrinth-v3-test.xml, broken.json

Not touched in this slice: the `settings` package, `NodeXmlWriter`, `OptionLink`, `AriadneAsset`, the slice-1 `NodeContractController` routes, the legacy `service/*` and `AriadneMongoBackend`.

`JsonNodeLibrary` and `MapCatalog` stay in the tree compiled and tested (their tests remain green) but stop being the runtime bean once `AriadneNodeLibrary` is wired in task 14. Session state and option prims are slice 4; nothing here reads or writes a session beyond the `sessionId` echo slice 1 already does.

---

### Task 1: Slug and URL-escape primitives

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/Slug.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/LslUrlEscape.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/SlugTest.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/LslUrlEscapeTest.java`

**Interfaces:**
- Produces: `static String Slug.of(String name)`; `static String LslUrlEscape.escaped(String s)`, `static int LslUrlEscape.escapedLength(String s)`, `static boolean LslUrlEscape.fits67(String s)`. Pure, no Spring, no I/O.

- [ ] **Step 1: Write the failing tests**

```java
package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SlugTest {
    @Test void a_name_becomes_lowercase_hyphenated() {
        assertThat(Slug.of("Chest pain 101")).isEqualTo("chest-pain-101");
    }
    @Test void punctuation_and_runs_collapse_to_one_hyphen() {
        assertThat(Slug.of("Chest pain 101 copy")).isEqualTo("chest-pain-101-copy");
        assertThat(Slug.of("Mr  Bell's  chest!")).isEqualTo("mr-bell-s-chest");
    }
    @Test void leading_and_trailing_separators_are_trimmed() {
        assertThat(Slug.of("  Chest Pain  ")).isEqualTo("chest-pain");
    }
    @Test void a_non_ascii_letter_is_dropped_through_its_separator() {
        assertThat(Slug.of("Chest caf\u00e9")).isEqualTo("chest-caf");
    }
}
```

```java
package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class LslUrlEscapeTest {
    @Test void only_ascii_alphanumerics_survive_unescaped() {
        assertThat(LslUrlEscape.escaped("Arrival")).isEqualTo("Arrival");
        assertThat(LslUrlEscape.escaped("a-1_b.c~d")).isEqualTo("a%2D1%5Fb%2Ec%7Ed");
    }
    @Test void a_space_becomes_percent_twenty_and_an_ampersand_percent_two_six() {
        assertThat(LslUrlEscape.escaped("Mr Bell")).isEqualTo("Mr%20Bell");
        assertThat(LslUrlEscape.escaped("&")).isEqualTo("%26");
    }
    @Test void the_budget_counts_escaped_characters_not_raw_ones() {
        assertThat(LslUrlEscape.escapedLength(" ".repeat(34))).isEqualTo(102);
        assertThat(LslUrlEscape.fits67(" ".repeat(34))).isFalse();
    }
    @Test void sixty_seven_escaped_characters_is_the_last_accepted_length() {
        assertThat(LslUrlEscape.escapedLength("a".repeat(64) + "&")).isEqualTo(67);
        assertThat(LslUrlEscape.fits67("a".repeat(64) + "&")).isTrue();
        assertThat(LslUrlEscape.fits67("a".repeat(65) + "&")).isFalse();
    }
}
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=SlugTest,LslUrlEscapeTest test`
Expected: `cannot find symbol` for `Slug` and `LslUrlEscape`.

- [ ] **Step 3: Implement both** `Slug.of` lowercases, replaces every character outside `[a-z0-9]` with `-`, collapses runs, and trims leading and trailing `-`. `LslUrlEscape.escaped` walks the string, keeps only `A-Z a-z 0-9`, and emits `%` plus the uppercase two-digit hex of each UTF-8 byte otherwise (this matches `llEscapeURL` exactly: "the function will escape any character not in `[a-zA-Z0-9]`", so `-`, `_`, `.` and `~` are escaped too, unlike RFC 3986); `escapedLength` is `escaped(s).length()`; `fits67` compares against 67. Both are static, final classes with a private constructor.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=SlugTest,LslUrlEscapeTest test`
Expected: `Tests run: 8, Failures: 0`.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): slug and llEscapeURL mirror with the 67 character budget"
```

---

### Task 2: The store holds maps

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapStatus.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/AuthoringException.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/AuthoringMap.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/InMemoryMapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/StoreConfiguration.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/InMemoryMapStoreTest.java`

**Interfaces:**
- Consumes: `Slug` from task 1.
- Produces: `enum MapStatus { DRAFT, PUBLISHED, ARCHIVED }`; `class AuthoringException extends RuntimeException` with `int status()`, `String message()`, and static factories `notFound`, `conflict`, `unprocessable`; `record AuthoringMap(String id, String slug, String name, String summary, Integer startNodeId, MapStatus status, int revision, boolean current, String createdBy, Instant createdAt, Instant updatedAt)`; `interface MapStore` with `Optional<AuthoringMap> map(String slug)`, `List<AuthoringMap> maps()`, `AuthoringMap createMap(String name, String summary, String createdBy)`, `AuthoringMap renameMap(String slug, String name)`, `AuthoringMap duplicate(String slug, String newName)`, `AuthoringMap archive(String slug)`; `@Bean MapStore mapStore(...)` in `StoreConfiguration`, in-memory unless `ariadne.store=mongo`.
- Error contract: `createMap` with a taken slug throws `AuthoringException.conflict("map chest-pain-101 already exists")` (409); any method with an unknown slug throws `AuthoringException.notFound("map not found: <slug>")` (404).

- [ ] **Step 1: Write the failing test**

```java
package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class InMemoryMapStoreTest {

    private final MapStore store = new InMemoryMapStore();

    @Test void create_makes_a_draft_at_revision_one_with_a_slug_and_no_start_node() {
        AuthoringMap m = store.createMap("Chest pain 101", "Rural ED triage", "ada@nosm.ca");
        assertThat(m.slug()).isEqualTo("chest-pain-101");
        assertThat(m.status()).isEqualTo(MapStatus.DRAFT);
        assertThat(m.revision()).isEqualTo(1);
        assertThat(m.startNodeId()).isNull();
        assertThat(m.current()).isFalse();
    }

    @Test void a_taken_slug_is_a_conflict() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        assertThatThrownBy(() -> store.createMap("Chest pain 101", "", "ada@nosm.ca"))
            .isInstanceOf(AuthoringException.class)
            .hasFieldOrPropertyWithValue("status", 409)
            .hasMessageContaining("chest-pain-101");
    }

    @Test void rename_keeps_the_slug() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        AuthoringMap m = store.renameMap("chest-pain-101", "Chest pain triage");
        assertThat(m.name()).isEqualTo("Chest pain triage");
        assertThat(m.slug()).isEqualTo("chest-pain-101");
    }

    @Test void list_includes_drafts_and_archiving_removes_one() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        store.createMap("Trauma 201", "", "ada@nosm.ca");
        store.archive("chest-pain-101");
        List<String> slugs = store.maps().stream().map(AuthoringMap::slug).toList();
        assertThat(slugs).containsExactly("trauma-201");
    }

    @Test void duplicate_makes_a_new_draft_under_a_new_slug() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        AuthoringMap copy = store.duplicate("chest-pain-101", "Chest pain 101 copy");
        assertThat(copy.slug()).isEqualTo("chest-pain-101-copy");
        assertThat(copy.status()).isEqualTo(MapStatus.DRAFT);
        assertThat(copy.revision()).isEqualTo(1);
        assertThat(copy.id()).isNotEqualTo(store.map("chest-pain-101").orElseThrow().id());
    }

    @Test void an_unknown_slug_is_a_404() {
        assertThatThrownBy(() -> store.renameMap("nope", "x"))
            .isInstanceOf(AuthoringException.class)
            .hasFieldOrPropertyWithValue("status", 404);
    }
}
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=InMemoryMapStoreTest test`
Expected: `cannot find symbol` for `MapStore`, `AuthoringMap`, `MapStatus`.

- [ ] **Step 3: Implement the records, the port and the in-memory store**

`AuthoringException` carries the HTTP status and message; the message is what a controller returns. `InMemoryMapStore` holds three `LinkedHashMap`s (maps by slug, and per-map node, link, asset and counter collections that later tasks fill). `createMap` builds the slug with `Slug.of`, refuses a taken slug with a 409, stamps `createdAt` and `updatedAt` from `Instant.now()`, and generates `id` with `UUID.randomUUID().toString()`. `archive` refuses when `current` is true with a 409 naming the map. `duplicate` copies the map shell only for now; tasks 4, 5 and 6 extend it to copy nodes, links and assets with fresh ids and leave the source unchanged.

`StoreConfiguration` declares `@Bean MapStore mapStore(@Value("${ariadne.store:inmemory}") String kind, ...)`; for `inmemory` it returns an `InMemoryMapStore`, and any other value throws an `IllegalStateException` naming the unsupported store (task 12 adds the `mongo` branch and the `MongoMapStore` class). Add `ariadne.store: ${ARIADNE_STORE:inmemory}` to `application.yml`.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=InMemoryMapStoreTest test`
Expected: `Tests run: 6, Failures: 0`.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): map records, the MapStore port and the in-memory store"
```

---

### Task 3: Map authoring over HTTP

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapController.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/AuthoringExceptionHandler.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/MapAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `MapStore`, `AuthoringMap`, `AuthoringException` from task 2.
- Produces (all JSON): `POST /api/authoring/maps` body `{"name","summary"}` → 201 with the map; `GET /api/authoring/maps` → 200 list; `GET /api/authoring/maps/{slug}` → 200 or 404; `PATCH /api/authoring/maps/{slug}` body `{"name"}` → 200; `POST /api/authoring/maps/{slug}/duplicate` body `{"name"}` → 201; `POST /api/authoring/maps/{slug}/archive` → 200. `AuthoringExceptionHandler` maps every `AuthoringException` to its status and body `{"error":"<message>"}`.

- [ ] **Step 1: Write the failing test**

```java
package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"ariadne.store=inmemory"})
@AutoConfigureMockMvc
class MapAuthoringControllerTest {

    @Autowired MockMvc mvc;

    @Test void create_answers_201_with_the_new_draft() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\",\"summary\":\"Rural ED triage\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("chest-pain-101")))
           .andExpect(jsonPath("$.status", is("DRAFT")))
           .andExpect(jsonPath("$.revision", is(1)))
           .andExpect(jsonPath("$.startNodeId").doesNotExist());
    }

    @Test void a_duplicate_slug_answers_409_naming_it() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"));
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", containsString("chest-pain-101")));
    }

    @Test void rename_keeps_the_slug() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"));
        mvc.perform(patch("/api/authoring/maps/chest-pain-101").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain triage\"}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.name", is("Chest pain triage")))
           .andExpect(jsonPath("$.slug", is("chest-pain-101")));
    }

    @Test void duplicate_answers_201_with_a_new_slug() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/duplicate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101 copy\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("chest-pain-101-copy")))
           .andExpect(jsonPath("$.status", is("DRAFT")));
    }

    @Test void the_list_shows_live_maps_and_archive_removes_one() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"));
        mvc.perform(get("/api/authoring/maps"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$[?(@.slug=='chest-pain-101')]", hasSize(1)));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/archive"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$[?(@.slug=='chest-pain-101')]", hasSize(0)));
    }

    @Test void an_unknown_map_is_a_404() throws Exception {
        mvc.perform(get("/api/authoring/maps/nope"))
           .andExpect(status().isNotFound())
           .andExpect(jsonPath("$.error", containsString("map not found")));
    }
}
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=MapAuthoringControllerTest test`
Expected: 404 on `POST /api/authoring/maps` because no mapping exists.

- [ ] **Step 3: Implement the controller and the advice**

`MapController` is a `@RestController @RequestMapping("/api/authoring/maps")` injecting `MapStore`. Request bodies are small records (`MapCreate(String name, String summary)`, `MapRename(String name)`) parsed by Jackson. `AuthoringExceptionHandler` is a `@RestControllerAdvice` with `@ExceptionHandler(AuthoringException.class)` returning `ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage()))`.

- [ ] **Step 4: Run it and the whole suite**

Run: `mvn -B -o test`
Expected: green (the slice-1 tests plus the new ones), under 30 s.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): map create, rename, list, duplicate and archive over HTTP"
```

---

### Task 4: Node authoring, text budget and concurrent edits

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/NodeType.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapNode.java`
- Modify: `src/main/java/com/nosm/elearning/ariadne/authoring/MapStore.java` (add node methods)
- Modify: `src/main/java/com/nosm/elearning/ariadne/authoring/InMemoryMapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/NodeController.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/NodeAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `LslUrlEscape` from task 1; `MapStore`, `SettingsStore` (`textImageMode`, `maxOptions`) from slice 1.
- Produces: `enum NodeType { START, MIDDLE, END }`; `record MapNode(int id, String mapId, String title, String text, NodeType type, int x, int y, boolean visitOnce, int revision, Instant updatedAt)`; store methods `MapNode createNode(String slug, String title, String text, NodeType type, int x, int y)`, `Optional<MapNode> node(String slug, int nodeId)`, `MapNode updateNode(String slug, int nodeId, String title, String text, NodeType type, int expectedRevision)`, `MapNode moveNode(String slug, int nodeId, int x, int y)`, `MapNode setVisitOnce(String slug, int nodeId, boolean visitOnce)`, `void deleteNode(String slug, int nodeId, boolean confirm)`, `AuthoringMap setStartNode(String slug, int nodeId)`.
- Produces (JSON): `POST /api/authoring/maps/{slug}/nodes` body `{"title","text","type","x","y"}` → 201; `GET .../nodes/{id}` → 200/404; `PATCH .../nodes/{id}` body `{"title","text","type","revision"}` → 200/409/422; `PATCH .../nodes/{id}/position` body `{"x","y"}` → 200; `PATCH .../nodes/{id}/visit-once` body `{"visitOnce"}` → 200; `DELETE .../nodes/{id}?confirm=true` → 200/409/422.
- Rules: node `id` is the next integer in its map starting at 1; creating the first node with type `START` sets the map start node; text whose `LslUrlEscape.escapedLength` exceeds 67 is a 422 `"the text exceeds the 67 character media page budget"` when `textImageMode=off`; changing the start node's type to `END` is 422 `"the start node cannot be an end node"`; a save whose `revision` is behind the stored one is 409 `"the node changed since it was loaded"`; moving does not change `revision`; deleting a node another node links to without `confirm` is 409 listing the source ids; deleting the start node while other nodes exist is 422 `"a new start node must be chosen first"`.

- [ ] **Step 1: Write the failing test** — cover, one test each: first node id 1 and start set; id per map (a second map's first node is also 1); edit text updates `updatedAt`; escaped length 68 is 422 and stores nothing; a text of 34 spaces is 422 because its escaped length is 102 even though its raw length is 34 (pins the budget to escaped length, not raw); escaped length 240 with `textImageMode=auto` is 200; start node to `END` is 422; middle to `END` is 200; move changes x,y and not revision; delete a referenced node without confirm is 409 naming the source; delete with confirm removes the node; deleting the start node with another node present is 422; saving with a stale revision is 409. Use `@SpringBootTest(properties={"ariadne.store=inmemory","ariadne.settings.file=target/test-settings.json"})` and the same `@BeforeEach` seeding as `SettingsControllerTest`.

```java
    @Test void the_first_node_is_id_one_and_becomes_the_start() throws Exception {
        givenMap("chest-pain-101");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Arrival\",\"text\":\"Mr Bell, 58, clutching his chest.\",\"type\":\"START\",\"x\":120,\"y\":80}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.id", is(1)))
           .andExpect(jsonPath("$.type", is("START")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.startNodeId", is(1)));
    }

    @Test void text_over_the_escaped_budget_is_refused_and_stores_nothing() throws Exception {
        givenMap("chest-pain-101");
        givenNode("chest-pain-101", "Mr Bell, 58.");
        String tooLong = "x".repeat(68);
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + tooLong + "\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("67 character media page budget")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is("Mr Bell, 58.")));
    }

    @Test void a_stale_revision_is_a_conflict() throws Exception {
        givenMap("chest-pain-101");
        givenNode("chest-pain-101", "Mr Bell, 58.");
        // another author saves first
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"first save\",\"revision\":1}"));
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"second save\",\"revision\":1}"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", containsString("changed since it was loaded")));
    }
```

`givenMap` and `givenNode` are private helpers that POST through MockMvc, so each test exercises the real endpoints in order.

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=NodeAuthoringControllerTest test`
Expected: 404 on the node routes.

- [ ] **Step 3: Implement the node half of the store and the controller** `MapNode.revision` is bumped on every field change and is what a save compares against; `moveNode` deliberately does not bump it, which is why a drag never creates a revision. The text rule lives in `MapService.checkText(String text)` and reads `SettingsStore.load().value("textImageMode")`; when the mode is `off` and `!LslUrlEscape.fits67(text)` it throws `AuthoringException.unprocessable("the text exceeds the 67 character media page budget")`. `deleteNode` walks the links of the map: any link whose `toNodeId` equals the deleted id makes an unconfirmed delete a 409 whose message lists `fromNodeId` values.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=NodeAuthoringControllerTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): node create, edit, text budget, move, delete and visit-once"
```

---

### Task 5: Ordered traversal links

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/Condition.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/ConditionOp.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapLink.java`
- Modify: `MapStore.java`, `InMemoryMapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/LinkController.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/LinkAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `MapStore`, `MapNode`, `NodeType` from task 4; `maxOptions` from `SettingsStore`.
- Produces: `enum ConditionOp { EQ, NE, LT, LTE, GT, GTE }`; `record Condition(String counter, ConditionOp op, int value)`; `record MapLink(int id, String mapId, int fromNodeId, Integer toNodeId, String label, int order, boolean hidden, Condition condition, int score, boolean recordsAnswer)`; store methods `MapLink addLink(String slug, int fromNodeId, Integer toNodeId, String label)`, `List<MapLink> links(String slug, int fromNodeId)`, `MapLink reorderLinks(String slug, int fromNodeId, List<Integer> idsInOrder)`, `MapLink setLinkHidden(String slug, int linkId, boolean hidden)`, `void deleteLink(String slug, int linkId)`.
- Produces (JSON): `POST /api/authoring/maps/{slug}/nodes/{fromId}/links` body `{"toNodeId","label"}` → 201 with `{"id","label","order","number","hidden","targetRef","condition"}` and optional `"warnings"`; `GET .../links` → 200 list with `number`; `PATCH /api/authoring/maps/{slug}/links/reorder` body `{"fromNodeId","ids":[...]}` → 200; `PATCH /api/authoring/maps/{slug}/links/{id}/hidden` body `{"hidden":true}` → 200; `DELETE /api/authoring/maps/{slug}/links/{id}` → 200.
- Rules: link `id` is the map's next link id and only ever increases, so a deleted id is never reused; `order` is assigned as current max + 1; `number` is the 1-based rank of the link among the node's visible links sorted by `order` (a private `rank` helper); an empty `label` is 422 `"the link label is required"`; a label over 60 characters is 422 `"the label may not exceed 60 characters"`; a target equal to the source node is 422 `"a link cannot point at its own node"`; a target that is not a node in this map is 422 `"the target is not a node in this map"`; two links to the same target are allowed; a second link with the same label on the same node adds `"duplicate-link-label"` to `warnings` but still succeeds; adding a visible link to a node already holding `maxOptions` visible links is 422 `"a node may hold at most 9 options"` (the number is the live `maxOptions`); an outgoing link from a node whose type is `END` is 422 `"an end node has no options"`; `reorderLinks` sets `order` from the given id list and rejects any list that is not a permutation of the node's link ids (422); `deleteLink` leaves the survivors' `order` as-is but their `number` re-ranks with no gap.

- [ ] **Step 1: Write the failing test** — one test each: first add answers 201 number 1; second add number 2; reorder keeps ids and swaps numbers; empty label 422; 61 character label 422 naming the limit; own node 422; cross-map target 422; two links to the same target succeed; a repeated label succeeds and returns the warning; the tenth visible link is 422 "at most 9 options"; a hidden link does not count against the cap; an end node refuses an outgoing link; deleting the middle link re-ranks the rest 1..n; a link id added after a delete is greater than every id seen before.

```java
    @Test void numbers_follow_authoring_order_and_rerank_after_a_delete() throws Exception {
        givenTrauma201();                 // 3 nodes, node 1 START, node 2 MIDDLE, node 3 END
        int a = addLink(1, 2, "Ask about radiation");
        int b = addLink(1, 2, "Ask about onset");
        int c = addLink(1, 3, "Straight to ECG");
        mvc.perform(delete("/api/authoring/maps/trauma-201/links/" + b)).andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/trauma-201/nodes/1/links"))
           .andExpect(jsonPath("$[0].id", is(a))).andExpect(jsonPath("$[0].number", is(1)))
           .andExpect(jsonPath("$[1].id", is(c))).andExpect(jsonPath("$[1].number", is(2)));
        assertThat(addLink(1, 2, "Repeat")).isGreaterThan(Math.max(a, Math.max(b, c)));
    }

    @Test void the_tenth_visible_link_is_refused_but_hidden_ones_do_not_count() throws Exception {
        givenTrauma201();
        for (int i = 0; i < 9; i++) addLink(1, 2, "Option " + i);
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Tenth\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("at most 9 options")));
        // hide one, and the slot frees up
        mvc.perform(patch("/api/authoring/maps/trauma-201/links/1/hidden").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":true}"));
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Tenth\"}"))
           .andExpect(status().isCreated());
    }
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=LinkAuthoringControllerTest test`
Expected: 404 on the link routes.

- [ ] **Step 3: Implement the link half of the store and the controller** The link id counter is a per-map `int nextLinkId` in the in-memory state that is only incremented. `rank` sorts the node's links by `order` and returns the 1-based position of the visible ones; both the list and the create response use it. The cap check counts visible links only. The controller returns a small `LinkView` record so `number`, `targetRef` and `warnings` render as JSON.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=LinkAuthoringControllerTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): ordered links, the option cap and stable link ids"
```

---

### Task 6: Ordered Ariadne assets

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/NodeAsset.java`
- Modify: `MapStore.java`, `InMemoryMapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/AssetController.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/AssetAuthoringControllerTest.java`

**Interfaces:**
- Consumes: `MapStore`, `MapNode` from task 4.
- Produces: `record NodeAsset(int id, int nodeId, String type, String name, String value, String target, int order)`; store methods `NodeAsset addAsset(String slug, int nodeId, String type, String name, String value, String target)`, `List<NodeAsset> assets(String slug, int nodeId)`, `NodeAsset reorderAssets(String slug, int nodeId, List<Integer> idsInOrder)`, `void removeAsset(String slug, int nodeId, int assetId)`.
- Produces (JSON): `POST /api/authoring/maps/{slug}/nodes/{id}/assets` body `{"type","name","value","target"}` → 201 with `{"id","type","name","value","target","order"}`; `GET .../assets` → 200 list in authoring order; `PATCH /api/authoring/maps/{slug}/nodes/{id}/assets/reorder` body `{"ids":[...]}` → 200; `DELETE /api/authoring/maps/{slug}/nodes/{id}/assets/{assetId}` → 200.
- Rules: valid types are `SLAnimation, SLSound, SLObject, SLNotecard, VPDText, VPDImage, VPDMedia`; an unknown type is 422 `"unknown asset type x; valid types are SLAnimation, SLSound, SLObject, SLNotecard, VPDText, VPDImage, VPDMedia"`; an empty `value` is 422 `"the asset value is required"`; an `SL*` type with a blank `target` is 422 `"an SL asset needs a target"`; a `VPD*` type needs no target and is accepted with `target` null; the screen types `VPDImage` and `VPDMedia` are mutually exclusive per node, so a second screen media asset is 422 `"only one screen media asset is allowed"`; a 13th asset on a node is 422 `"a node may hold at most twelve assets"`; a `name` over 64 characters is 422 `"the asset name may not exceed 64 characters"`; a `value` over 1024 characters is 422 `"the asset value may not exceed 1024 characters"`; `removeAsset` renumbers `order` 1..n; a `VPDImage` value is a full parcel media URL and is stored verbatim.

- [ ] **Step 1: Write the failing test** — one test each: first SL asset order 1; assets keep authoring order; unknown type 422 listing the valid types; empty value 422; SL asset without target 422; VPD asset without target 201; a second VPDImage 422; a VPDImage keeps the parcel URL verbatim; the thirteenth asset 422; a 65 character name 422; a 1025 character value 422; removing the first of three renumbers the rest 1,2.

```java
    @Test void screen_media_is_single_and_an_sl_asset_needs_a_target() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1, "{\"type\":\"VPDImage\",\"name\":\"ecg\",\"value\":\"http://media.example/ecg.jpg\"}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.order", is(1)));
        addAsset("chest-pain-101", 1, "{\"type\":\"VPDImage\",\"name\":\"cxr\",\"value\":\"http://media.example/cxr.jpg\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("only one screen media asset")));
        addAsset("chest-pain-101", 1, "{\"type\":\"SLSound\",\"name\":\"monitor\",\"value\":\"beep\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("an SL asset needs a target")));
    }
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: 404 on the asset routes.

- [ ] **Step 3: Implement the asset half of the store and the controller** A private enum or `Set<String> VPD = {VPDText,VPDImage,VPDMedia}` and `SCREEN = {VPDImage,VPDMedia}` drive the target rule and the single-screen rule. `order` is assigned as current max + 1 on add and rewritten 1..n on remove. `duplicate` (task 2) copies assets with fresh ids and the same `order`, which task 6's last test asserts by duplicating a map that already holds assets. The copy of a map also carries its counters and their node effects, remapped to the fresh node ids, so a copied link condition still resolves against the copy rather than pointing at a counter that is absent (task 7 step 5).

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=AssetAuthoringControllerTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): ordered Ariadne assets with type, target and size rules"
```

---

### Task 7: Counters, node effects and link conditions

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/Counter.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/NodeCounterEffect.java`
- Modify: `MapStore.java`, `InMemoryMapStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/CounterController.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/CounterAndConditionControllerTest.java`

**Interfaces:**
- Consumes: `MapStore`, `MapLink`, `Condition`, `ConditionOp` from task 5.
- Produces: `record Counter(String mapId, String name, int startValue, boolean visible, int outOf)`; `record NodeCounterEffect(int nodeId, String counter, int delta)`; store methods `Counter createCounter(String slug, String name, int startValue, boolean visible, int outOf)`, `List<Counter> counters(String slug)`, `NodeCounterEffect setNodeEffect(String slug, int nodeId, String counter, int delta)`, `MapLink setLinkCondition(String slug, int linkId, String counter, ConditionOp op, int value)`, `List<NodeCounterEffect> effects(String slug, int nodeId)`.
- Produces (JSON): `POST /api/authoring/maps/{slug}/counters` body `{"name","startValue","visible","outOf"}` → 201; `GET /api/authoring/maps/{slug}/counters` → 200; `PUT /api/authoring/maps/{slug}/nodes/{id}/effects/{counter}` body `{"delta"}` → 200; `PUT /api/authoring/maps/{slug}/links/{linkId}/condition` body `{"counter","op","value"}` → 200.
- Rules: a repeated counter name in a map is 409 `"counter aspirin_given already exists"`; a node effect or a link condition that names a counter not defined in the map is 422 `"unknown counter x"`; an operator outside `eq, ne, lt, lte, gt, gte` is 422 `"unsupported operator contains; supported operators are eq, ne, lt, lte, gt, gte"`; `ConditionOp` is parsed case-insensitively from the request.

- [ ] **Step 1: Write the failing test** — one test each: create a counter answers 201 and appears in the list with `visible`; a duplicate name 409; setting a node effect answers 200; a link condition on a known counter answers 200; an unknown counter on an effect and on a condition is 422 "unknown counter"; an unsupported operator is 422 listing the six operators.

```java
    @Test void a_counter_is_unique_and_an_unknown_operator_lists_the_supported_ones() throws Exception {
        givenMapWithNode("chest-pain-101");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/counters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"aspirin_given\",\"startValue\":0,\"visible\":true,\"outOf\":1}"))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/chest-pain-101/counters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"aspirin_given\",\"startValue\":0,\"visible\":true,\"outOf\":1}"))
           .andExpect(status().isConflict());
        mvc.perform(put("/api/authoring/maps/chest-pain-101/links/1/condition").contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"aspirin_given\",\"op\":\"contains\",\"value\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("eq, ne, lt, lte, gt, gte")));
    }
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=CounterAndConditionControllerTest test`
Expected: 404 on the counter routes.

- [ ] **Step 3: Implement the counter half of the store and the controller** `createCounter` refuses a repeated name with a 409. `setNodeEffect` and `setLinkCondition` both resolve the counter name against the map's counters and throw a 422 when it is missing. `ConditionOp.parse` upper-cases, maps the six names, and throws the 422 otherwise.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=CounterAndConditionControllerTest test`
Expected: all green.

- [ ] **Step 5: Copy counters and effects when a map is duplicated** `duplicate`'s deep copy (task 6) already renumbers nodes, links and assets. Extend it to also copy the map's counters and every node effect, remapping each effect's node id to the fresh node id, and copying link conditions verbatim (they already are, task 5), so a duplicated map's conditions resolve against the copy. Add one test: create a map with a node, a link, a counter and a condition on that link; duplicate it; assert the copy lists the same counter and that its effect/condition resolve (the copy serves no unknown-counter error), and the source is unchanged.

Run: `mvn -B -o -Dtest=CounterAndConditionControllerTest test`
Expected: all green.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat(authoring): counters, node effects and link conditions"
```

---

### Task 8: The map validator

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/DraftMap.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/ValidationError.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MapValidator.java`
- Modify: `MapStore.java`, `InMemoryMapStore.java` (add `draft`)
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/PublishController.java` (validate route only this task)
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/MapValidatorTest.java`

**Interfaces:**
- Consumes: every record from tasks 2 to 7.
- Produces: `record DraftMap(AuthoringMap map, List<MapNode> nodes, List<MapLink> links, Map<Integer,List<NodeAsset>> assets, List<Counter> counters, Map<Integer,List<NodeCounterEffect>> effects)`; `MapStore.draft(String slug)`; `record ValidationError(String code, Integer nodeId, String message)`; `MapValidator.validate(DraftMap)` returning `List<ValidationError>`; `POST /api/authoring/maps/{slug}/validate` → 200 `{"valid":false,"errors":[{"code","nodeId","message"}]}`.
- Rules and codes: `no-start-node` when `startNodeId` is null; `unreachable-node` for every node not reachable from the start by following links; `dead-end-node` for a non-`END` node with no outgoing link; `link-order-gap` when a link's `number` is not the 1-based rank (i.e. the visible order is not contiguous); `too-many-options` when a node holds more than the live `maxOptions` visible links; `text-too-long` when the mode is `off` and the text does not fit 67 escaped characters; `missing-target` when a visible link's target node is absent. `validate` collects every error, not the first, and every error that concerns a node carries that node's `id`. Text over the budget is not an error when the mode is `auto` or `always`.

- [ ] **Step 1: Write the failing test** — one test each: a map with no start node yields `no-start-node`; a map with a start and an unlinked node yields `unreachable-node` for that node id; a middle node with no outgoing link yields `dead-end-node`; a node holding more visible links than `maxOptions` yields `too-many-options`; a node whose text is 68 escaped characters under mode `off` yields `text-too-long`, and the same map under `auto` yields none; a visible link to a node id that does not exist yields `missing-target`; a map with three separate faults reports all three, each naming its node.

```java
    @Test void every_fault_is_reported_at_once_each_naming_its_node() {
        DraftMap d = draftWith(
            map(start=1),
            nodes(node(1, START), node(2, MIDDLE), node(3, MIDDLE), node(4, END)),
            links(link(1, from=1, to=2, number=1))   // 3 and 4 are unreachable; 2 is a dead end
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).extracting(ValidationError::code)
            .contains("unreachable-node", "dead-end-node");
        assertThat(errors).filteredOn(e -> e.code().equals("unreachable-node"))
            .extracting(ValidationError::nodeId).containsExactlyInAnyOrder(3, 4);
        assertThat(errors).filteredOn(e -> e.code().equals("dead-end-node"))
            .extracting(ValidationError::nodeId).containsExactly(2);
    }
```

The builder helpers (`draftWith`, `map`, `node`, `link`, `validator`) are private methods in the test.

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=MapValidatorTest test`
Expected: `cannot find symbol` for `MapValidator` and `DraftMap`.

- [ ] **Step 3: Implement the validator and the validate route** `MapValidator` is a Spring component taking `SettingsStore` for `maxOptions` and `textImageMode`. Reachability is a breadth-first walk from `startNodeId`. The validate route calls `store.draft(slug)` and returns the list.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=MapValidatorTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): the map validator with every fault reported at once"
```

---

### Task 9: Publish, roll back and unpublish

**Files:**
- Modify: `MapStore.java`, `InMemoryMapStore.java`
- Modify: `src/main/java/com/nosm/elearning/ariadne/authoring/PublishController.java` (add publish, rollback, unpublish)
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/PublishControllerTest.java`

**Interfaces:**
- Consumes: `MapValidator`, `DraftMap`, `ValidationError` from task 8.
- Produces: store methods `AuthoringMap publish(String slug)`, `List<Integer> revisions(String slug)`, `Optional<DraftMap> published(String slug, Integer revision)`, `AuthoringMap rollback(String slug, int revision)`, `AuthoringMap unpublish(String slug)`; routes `POST /api/authoring/maps/{slug}/publish` → 200 or 422 with the validator's errors; `POST /api/authoring/maps/{slug}/rollback` body `{"revision"}` → 200; `POST /api/authoring/maps/{slug}/unpublish` → 200.
- Rules: `publish` first runs the validator and, if there is any error, throws 422 carrying the whole error list; on success it copies the draft into an immutable snapshot under the new revision, sets `status=PUBLISHED`, and sets `revision = revision + 1` (a fresh map created at revision 1 first publishes as revision 2). A snapshot is never mutated by later draft edits. Editing a published map's draft leaves `published(slug, revision)` unchanged; publishing again mints the next revision. `rollback(slug, n)` requires a stored revision `n` (404 otherwise), pins `revision` to `n` and keeps `status=PUBLISHED`. `unpublish` sets `status=DRAFT` and keeps the snapshots, so the served map is gone but a republish can restore it. Publishing never touches `current`.

- [ ] **Step 1: Write the failing test** — one test each: publishing an invalid map is 422 and lists every error code; publishing a valid map answers 200 with `status=PUBLISHED` and `revision=2`; the snapshot holds the draft's node count; editing the draft after publish does not change `published(slug,2)`; a second publish mints revision 3; rollback to 2 answers 200 and `revision` is 2 again; rollback to a revision that was never published is 404; unpublish answers 200 with `status=DRAFT`; publishing does not set `current`.

```java
    @Test void a_published_revision_is_immutable_while_the_draft_moves_on() throws Exception {
        givenValidMap("chest-pain-101", 6);           // 6 nodes, valid
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("PUBLISHED")))
           .andExpect(jsonPath("$.revision", is(2)));
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"edited after publish\",\"revision\":1}"));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/revisions/2/nodes"))
           .andExpect(jsonPath("$[*].text", not(hasItem("edited after publish"))));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(jsonPath("$.revision", is(3)));
    }

    @Test void an_invalid_map_is_not_published() throws Exception {
        givenMap("chest-pain-101");                    // no start node
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.errors[*].code", hasItem("no-start-node")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.status", is("DRAFT")));
    }
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=PublishControllerTest test`
Expected: 404 on the publish route.

- [ ] **Step 3: Implement snapshots in the store and the routes** Keep a per-map `Map<Integer,DraftMap> snapshots`. `publish` deep-copies the current draft into a new immutable `DraftMap` (records are already immutable, so a plain copy of the lists is enough). The 422 body is `{"errors":[...]}` by throwing an `AuthoringException` that carries the list, or by returning the body directly from the controller after a pre-check. The extra read route `GET .../revisions/{n}/nodes` is added for the test and for slice 3's diff view.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=PublishControllerTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): publish, immutable revisions, rollback and unpublish"
```

---

### Task 10: The runtime serves the published revision

**Files:**
- Modify: `src/main/java/com/nosm/elearning/ariadne/authoring/MapStore.java`, `InMemoryMapStore.java` (add `setCurrent`, `currentSlug`)
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/CurrentMapController.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/AriadneNodeLibrary.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/SessionCounters.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/CounterView.java`
- Modify: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeView.java` (add `List<CounterView> counters`)
- Modify: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeXmlWriter.java` (emit `<counters>`)
- Modify: `StoreConfiguration.java` (wire `AriadneNodeLibrary` as the `NodeLibrary` bean)
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/CurrentMapControllerTest.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/AriadneNodeLibraryTest.java`

**Interfaces:**
- Consumes: everything from tasks 1 to 9, plus the slice-1 `NodeLibrary`, `NodeView`, `OptionLink`, `AriadneAsset`, `NodeXmlWriter`, `NodeContractController`.
- Produces: `MapStore.setCurrent(String slug)` (a slug must be published, else 422; setting one clears any other), `MapStore.currentSlug()` returning `Optional<String>`; route `POST /api/authoring/current` body `{"slug"}` → 200; `record CounterView(String name, int value, int outOf)`; `AriadneNodeLibrary implements NodeLibrary` reading the published snapshot; `SessionCounters` an in-memory per-session counter map.
- Rules: `publishedNode(slug, nodeId)` resolves the map's pinned published revision and returns a `NodeView` built from the snapshot's node, its links in `order`, and its assets in `order`; conditions are evaluated against the session's counters; a link whose condition is false is dropped before numbering, so the visible links number 1..n with no gap; a node's effects are applied once per session on the first visit to that node and the resulting visible counters ride on the `NodeView`; a hidden counter is never emitted; `currentMapSlug()` returns the slug that is both `current` and `PUBLISHED`; the runtime `GET /api/node/{id}` still resolves through `currentMapSlug()`, so a published map that is not current is reachable only by its `/api/map/{slug}/node/{id}` route.
- Deferred within this slice and named here so nothing is silently dropped: the answer record and the score a link awards (feature 06's "awards 5 points") need the session prim pool that is slice 4; this slice stores `MapLink.score` and `MapLink.recordsAnswer` and publishes them, but the runtime response does not yet write an answer record. Slice 4 wires it.

- [ ] **Step 1: Write the failing tests** — `CurrentMapControllerTest`: setting a published map as current answers 200; setting an unpublished map is 422; setting a second map moves `current` off the first; `AriadneNodeLibraryTest`: a published map's node reads back with its links numbered 1..n; a node with a counter effect and `visible=true` emits `<counters>` in the XML with `value` and `out_of`; a hidden counter is absent; a link whose condition fails is dropped and the survivors renumber with no gap; an unpublished map's slug has no node.

```java
    @Test void a_failing_condition_drops_the_link_and_renumbers_the_rest() {
        // map: node 1 START with counter-out effect on aspirin_given (+1) and two links,
        //        link a (no condition) -> node 2, link b (aspirin_given gt 0) -> node 3
        givenPublishedMapWithCondition("chest-pain-101");
        String first = library.publishedNode("chest-pain-101", 1).orElseThrow()... // after a session with 0 doses
        String second = library.publishedNode("chest-pain-101", 1).orElseThrow()... // after the effect lands
        // with the counter still 0 the only visible option is number 1; once it is satisfied both are 1 and 2
    }

    @Test void a_visible_counter_rides_on_the_node_xml() throws Exception {
        givenPublishedMapWithCounter("chest-pain-101");
        String xml = writer.toXml(library.publishedNode("chest-pain-101", 1, "9f2c41").orElseThrow(), "9f2c41", 9);
        assertThat(xml).contains("aspirin_given").contains("value=\"0\"").contains("out_of=\"1\"");
    }
```

The exact shape of the `NodeView` with counters is asserted with the existing `LslFlatParser` used by `LslContractTest`, so the read is checked the same way the controller parses it.

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=CurrentMapControllerTest,AriadneNodeLibraryTest test`
Expected: `cannot find symbol` for `AriadneNodeLibrary`, `CounterView`.

- [ ] **Step 3: Implement the library, the counter view and the XML block** `NodeView` gains `List<CounterView> counters`, defaulting to an empty list so the slice-1 tests still pass. `NodeXmlWriter` emits `<counters>` with one `<counter name=".." value=".." out_of=".." />` per entry only when the list is not empty, after `<assets>`. `AriadneNodeLibrary` builds the `OptionLink` list by filtering on conditions, then numbering the survivors. `StoreConfiguration` replaces the `JsonNodeLibrary` bean with `AriadneNodeLibrary`; `JsonNodeLibrary` and its tests stay in the tree, just unused as the bean.

- [ ] **Step 4: Run the whole suite**

Run: `mvn -B -o test`
Expected: green, still under 30 s, no MongoDB.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): the runtime serves the published revision with counters and conditions"
```

---

### Task 11: Import an OLab map

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/ImportReport.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/OLabImporter.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/ImportController.java`
- Test resources: `src/test/resources/olab4-export-test.json`, `src/test/resources/labyrinth-v3-test.xml`, `src/test/resources/broken.json`
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/ImportControllerTest.java`

**Interfaces:**
- Consumes: `MapStore`, `MapNode`, `MapLink`, `NodeType`, `Slug`.
- Produces: `record ImportReport(String slug, int nodes, int links, List<String> unsupported)`; `OLabImporter.importJson(JsonNode export)` and `OLabImporter.importLegacyXml(String xml)` returning a draft-producing intermediate; route `POST /api/authoring/import` body `{"fileName","content","dryRun"}` → 201 with a report (dry run 200, no map); duplicate slug 409; unparseable content 422 naming the line and column; more than 2000 nodes 422 `"the map has more than 2000 nodes"`.
- Rules: the fixture `olab4-export-test.json` holds 6 nodes and 7 links; titles and text are carried; link topology survives id remapping, so a link that pointed at source node 3 points at the new node whose source id was 3. Unsupported elements (a question bank, a lightning rule) are collected in `unsupported` and do not abort the import. The legacy `labyrinth-v3-test.xml` holds 8 nodes whose root element is the start node. `dryRun=true` returns the report and creates nothing. Imported maps are `DRAFT` at revision 1 with no assets.

- [ ] **Step 1: Write the failing test** — one test each: importing the OLab export answers 201 with `nodes=6, links=7`; the created map is a draft at revision 1; the titles and text of node 1 match the fixture; a link topology check follows node 3's links to the remapped ids; the question bank and lightning rule appear in `unsupported`; a dry run answers 200 and leaves the map list empty; importing a slug that already exists is 409; `broken.json` is 422 and the error names a line and a column; the legacy XML import answers 201 with 8 nodes and a start node equal to its root; a synthetic export with 2001 nodes is 422.

```java
    @Test void a_broken_file_creates_nothing_and_names_the_position() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileName\":\"broken.json\",\"content\":\"" + escaped("broken.json") + "\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("line")))
           .andExpect(jsonPath("$.error", containsString("column")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }
```

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=ImportControllerTest test`
Expected: 404 on the import route.

- [ ] **Step 3: Implement the importer** `OLabImporter` parses with Jackson's `ObjectMapper` for JSON and `DocumentBuilderFactory` for the legacy XML. It builds a `List<MapNode>` and `List<MapLink>` in memory, remaps source node ids to 1..n, derives the slug from the map name with `Slug.of`, and hands them to `MapStore.createMap` plus node and link inserts. Jackson's `JsonProcessingException` carries `getLocation().getLineNr()` and `getColumnNr()`, which become the 422 message. Read the fixture files with `getResourceAsStream` so the test does not depend on the working directory.

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=ImportControllerTest test`
Expected: all green.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(authoring): import OLab JSON and legacy labyrinth XML as a draft"
```

---

### Task 12: The MongoDB store and the manual verification

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/authoring/MongoMapStore.java`
- Modify: `StoreConfiguration.java` (the `mongo` branch)
- Modify: `src/main/java/com/nosm/elearning/ariadne/AriadneApplication.java` (make the legacy eager `MongoClient` bean lazy or conditional so a test context never probes Mongo)
- Test: `src/test/java/com/nosm/elearning/ariadne/authoring/MongoMapStoreIT.java` (skipped unless `ARIADNE_MONGO_TEST=true`)
- Docs: append a run section to `docs/specs/ariadne-node-editor/README.md`

**Interfaces:**
- Consumes: `MapStore` from tasks 2 to 10.
- Produces: `MongoMapStore implements MapStore` over two collections, `ariadne_maps` (one document per map, with the draft and the `snapshots` sub-documents) and `ariadne_current` (a single document holding the current slug).
- Rules: the class must compile and the whole suite must stay green and Mongo-free; every method mirrors `InMemoryMapStore`'s contract, including the typed `AuthoringException` and the never-reused link id. The suite must also stop probing Mongo: today every `@SpringBootTest` logs a caught connect attempt from the eager `MongoClient` bean in `AriadneApplication.java` (legacy, slice 0), which violates the global constraint "no test may contact MongoDB" in spirit; make that bean `@Lazy` or conditional on `ariadne.store=mongo` so a context that runs against `InMemoryMapStore` never opens a socket.

- [ ] **Step 1: Write the guarded integration test**

```java
@SpringBootTest(properties = {"ariadne.store=mongo", "ariadne.mongo.uri=mongodb://127.0.0.1:27017/ariadne_test"})
@EnabledIfEnvironmentVariable(named = "ARIADNE_MONGO_TEST", matches = "true")
class MongoMapStoreIT {
    @Autowired MapStore store;

    @Test void a_map_created_published_and_read_survives_a_round_trip() {
        AuthoringMap m = store.createMap("Round trip " + System.nanoTime(), "", "ada@nosm.ca");
        store.publish(m.slug());
        assertThat(store.published(m.slug(), m.revision() + 1)).isPresent();
    }
}
```

- [ ] **Step 2: Run and confirm it is skipped**

Run: `mvn -B -o -Dtest=MongoMapStoreIT test`
Expected: `Tests run: 1, Skipped: 1` and no connection attempt.

- [ ] **Step 3: Implement `MongoMapStore`** Use the MongoDB Java driver already on the classpath. Serialize the records with Jackson and store them as a single map document holding `draft` and `snapshots` arrays; keep a `nextLinkId` per map. The `mongo` branch of `StoreConfiguration` reads `ariadne.mongo.uri` and builds the store.

- [ ] **Step 4: Stop the eager Mongo probe during tests** In `AriadneApplication.java`, make the legacy `MongoClient` bean lazy or conditional (for example `@Lazy` or `@ConditionalOnProperty(name = "ariadne.store", havingValue = "mongo")`) so a context booted with `ariadne.store=inmemory` never attempts a Mongo connection. Confirm the change by running the full suite and checking the startup log no longer shows a connect attempt.

Run: `mvn -B -o test`
Expected: green, and no Mongo connection attempt in the log.

- [ ] **Step 5: Verify against a real MongoDB locally, by hand**

```bash
cd /home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j
# a local Mongo must be running; the legacy backend already expects one
ARIADNE_MONGO_TEST=true mvn -B -o -Dtest=MongoMapStoreIT test
ARIADNE_STORE=mongo mvn -B -o spring-boot:run &
curl -s -X POST localhost:8080/ariadne/api/authoring/maps -H 'Content-Type: application/json' -d '{"name":"Chest pain 101"}'
curl -s -X POST localhost:8080/ariadne/api/authoring/maps/chest-pain-101/nodes -H 'Content-Type: application/json' -d '{"title":"Arrival","text":"Mr Bell, 58.","type":"START","x":0,"y":0}'
curl -s -X POST localhost:8080/ariadne/api/authoring/maps/chest-pain-101/publish
curl -s -X POST localhost:8080/ariadne/api/authoring/current -H 'Content-Type: application/json' -d '{"slug":"chest-pain-101"}'
curl -s "localhost:8080/ariadne/api/node/1?sessionId=9f2c41"
```

Expected: the last call returns the node XML with `Mr Bell, 58.` and the reset sentinel behaviour slice 1 verified, read back through the Mongo store. If no local Mongo is available, stop and report it rather than faking the result; the unit suite is already green without it.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat(authoring): the MongoDB MapStore behind ariadne.store=mongo"
```

---

## Self-review

- **Spec coverage:** `02` task 3, `03` task 4, `04` task 5, `05` task 6, `06` tasks 7 and 10, `07` tasks 8 and 9, `11` task 11; `01` deferred to slice 3 by the user's decision. Every scenario named in the Review Focus section has a test in a named task.
- **Type consistency:** `MapStore` accumulates methods across tasks 2, 4, 5, 6, 7, 8, 9 and 10; each later task only adds, never renames. `AuthoringException(status, message)` is the one error channel from task 2 through task 11. `DraftMap` from task 8 is the single aggregate that validation, publish and the runtime all read.
- **Deferred, named rather than forgotten:** roles and sign in (`01`), the answer record and score write (feature 06, needs the slice-4 session prim pool), option prims and the live session pin.
- **No `TODO` or placeholder in any task.**

## Roadmap after this slice

Slice 3 adds the editor SPA, the settings page and roles. Slice 4 rewrites the in-world controller (rez and despawn a pool of number prims 1 to 9, add `option-prims-incomplete` and `option-count-invalid`) and writes the answer record that task 10 leaves out. Slice 5 is the renderer. The Outworldz sculpt assets for number prims (recorded in the slice-1 ledger) are for slice 4, not this one.

## Execution method

Two ways to work this plan. Pick one before starting.

- **Subagent-driven** (`superpowers:subagent-driven-development`): I hand each task to a fresh subagent that implements and self-reviews, then a second subagent reviews the diff, and I apply the fixes. Best when you want each task checked by a different context and you are willing to spend the tokens.
- **Native** (`superpowers:executing-plans`): I work the tasks in this session, in order, committing after each, pausing only for a genuine blocker. Best when you want to watch the work happen and keep the token cost down.

Say which one, and I start.

