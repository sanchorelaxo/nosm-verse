# Ariadne Node Traversal Editor - Specification (Gherkin)

Status: draft v2. Approach B approved. Decisions D1 to D5 recorded.
Date: 2026-11-30
Target: `/home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j`
Reference implementation to rekindle: `https://github.com/olab/OLab4` (last commit 1f1dc90, 2022-10-30)

## 1. Problem

Ariadne is a decision tree ("labyrinth") engine. An author defines a map of
nodes, each node shows text and media, and each node offers a number of
choices. In world, an avatar picks a choice by touching a numbered prim. The
controller fetches the next node over HTTP and dispatches that node's Ariadne
assets (animation, sound, inventory item, parcel media URL).

There is no authoring tool. Nodes are hand written into MongoDB, the
controller is configured by notecard, and the editor from the 2009 PHP stack
is gone. OLab4 is the last known good authoring product: PHP 8 Laravel API
(`OLab4-api`) plus a Vue designer (`OLab4-designer`), last touched 2022.

The goal is a web editor that authors the same decision tree OLab4 authors,
adds the Ariadne specific piece OLab4 never had (asset assignment per node),
and speaks the exact XML dialect `controller.lsl` already parses.

## 2. What exists today (verified in this session)

Backend (`VERSE/src/ariadne4j`):
- Spring Boot 3.2, Java 21, context path `/ariadne`, port 8080.
- `NodeController`: `GET /api/node/{nodeId}?sessionId=...` returns XML;
  `POST /api/node/{nodeId}/answer`; `GET /api/node/case/{caseId}`;
  `GET /api/node/health`.
- MongoDB `ariadne`: `cases`, `nodes`, `sessions` (1 hour TTL), `users`,
  `assetTypes` (26 rows).
- `CaseService.getAllCases()` and `getCasesByFilter()` are stubs returning
  empty lists. There is no write path: no create, update or delete.

In world (`VERSE/src/ariadne/lsl`):
- `controller.lsl` parses `<asset>` as child elements `id`, `type`, `name`,
  `value`, `target`; parses `<link label="..." ref="..."/>` into `linkLabels`
  and `linkRefs`; reads `<content>`; falls back to `<option>` text when no
  links exist.
- Choice handling: `option_option(num)` takes `llList2String(linkRefs, num)`,
  a zero based index. The chat command `option <n>` and the `option=` message
  both pass the printed number straight through.
- `ariadne_link_assign.lsl` binds a prim to a node id and sends `node=<id>`.
- `media_relay.lsl` sets parcel media from a URL on channel -63342.
- The media page is one URL built in `option_text()`:
  `llGetSubString(llEscapeURL(localtext), 0, 66)`, so node text is truncated
  at 67 URL escaped characters.

## 3. Findings that shape the design

F1. The runtime XML has no links. `AriadneMongoBackend.buildNodeXML` emits
`<node><id><title><content><questions><assets>` and zero `<link>` elements
(verified: `s.count('<link') == 0`). The controller's `linkRefs` is therefore
always empty, `option=N` resolves to nothing, and in-world traversal cannot
advance past the first node. The editor alone does not fix this; the builder
must emit links.

F2. Option numbering is off by one. Prims are numbered from 1 and send
`option=N`, but the controller indexes `linkRefs` from 0. Prim 1 selects the
second link. The translation belongs in the contract and in a scenario.

F3. Asset order is dispatch order. The controller runs assets in the order it
parses them (`assetIds`), so the editor must persist an explicit sequence and
the builder must emit in that sequence.

F4. Assets are child elements, not attributes. The 2009 code wrote
`<asset type=... value=...>`; `parseAssets` reads child tags. Child elements
are the written form; attributes remain readable for old payloads only.

F5. The visible text budget is 67 URL escaped characters, measured from
`llGetSubString(llEscapeURL(localtext), 0, 66)`. This is a hard display limit,
not a style preference. Decision D3 makes it a save and publish error.

F6. Sessions last one hour and carry a client generated id. An edit published
mid-session must not mutate the tree a player is standing in.

F7. There is no authentication. The old `C.java` carried a hard coded remote
user and plaintext password. The authoring surface needs real auth and those
constants must not come back.

F8. Static UI is already served from `VERSE/src/ariadne/server/` through
`spring.web.resources.static-locations`, so a built editor bundle needs no new
deployment unit.

F9. Six prims are no longer a fixed input device. Decision D4 replaces the
pre-bound prim set with a per-node rez: the controller reads the option count
from the node response, rezzes that many prims, and gives each one a distinct
answer token. The old `set <name>:<nodeid>` binding cannot express "option 2
of node 12" and is retired for traversal.

## 4. Domain model (from OLab4, trimmed to what Ariadne needs)

Map (a case; OLab `maps`): `id`, `slug`, `name`, `abstract`, `type`,
`start_node_id`, `status` (`draft`, `published`, `archived`), `revision`,
`current` (boolean, exactly one map is current deployment wide),
`created_by`, `created_at`, `updated_at`.

Node (OLab `map_nodes`): `id` (integer, unique inside a map), `map_id`,
`title`, `text` (the `<content>` shown in world), `type_id` (`start`, `middle`,
`end`), `x`, `y`, `visit_once`, `created_at`, `updated_at`.

Link, one option (OLab `map_node_links` plus `map_question_responses`): `id`
(integer, stable identity, unique in the map), `map_id`, `from_node_id`,
`to_node_id`, `label`, `order` (display order, contiguous from 1 per source
node), `hidden`, `condition` (optional counter rule), `score`, `records_answer`.

Asset binding (Ariadne only): `id` (integer, sequence on the node), `node_id`,
`type` (one of the 26 `assetTypes` rows), `name`, `value`, `target`, `order`.

Counter (OLab `map_counters`, `map_node_counters`, `map_counter_rules`): `name`,
`start_value`, `visible`, `out_of`; node effect `delta`; link condition
`{counter, op, value}` with op in `eq`, `ne`, `lt`, `lte`, `gt`, `gte`.

Session (OLab `user_sessions`, current Mongo `sessions`): `id`, `map_id`,
`map_revision`, `node_id`, `player_key`, `player_name`, `answers[]` (`node_id`,
`link_id`, `order`, `label`, `at`), `counters`, `score`, `created_at`,
`expires_at`.

Roles: `reader` (read maps and previews), `editor` (create and edit drafts),
`publisher` (publish, roll back, archive, change the current map). More roles
later; the model stores a role name per account, not a boolean.

## 5. Runtime contract (the part that must not drift)

`GET /ariadne/api/map/{mapSlug}/node/{nodeId}?sessionId={id}` returns
`application/xml`, UTF-8:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<node id="12" label="Chest pain triage" terminal="false">
  <id>12</id>
  <title>Chest pain triage</title>
  <content>Mr Bell is pale and sweating.</content>
  <session id="9f2c41" type="OL"/>
  <sessionId>9f2c41</sessionId>
  <assets>
    <asset>
      <id>1</id>
      <type>SLAnimation</type>
      <name>clutch_chest</name>
      <value>2fb1c0d4-0a1e-4a6f-9d38-6c1f0b2e77a1</value>
      <target>a1b2c3d4-1111-2222-3333-444455556666</target>
    </asset>
  </assets>
  <links count="3" max="9">
    <link id="57" number="1" label="Ask about radiation" ref="13"/>
    <link id="58" number="2" label="Start oxygen" ref="14"/>
    <link id="61" number="3" label="Order ECG" ref="15"/>
  </links>
  <counters>
    <counter name="aspirin_given" value="0" out_of="1"/>
  </counters>
</node>
```

Rules:
- `count` is the number of links in this response and therefore the number of
  prims the controller must rez. The controller never assumes six.
- `max` is the configured cap (`maxOptions`, default 9, edited on the settings
  page, delivered as `GET /ariadne/api/settings`). `count` never
  exceeds `max`, and publish refuses a node whose visible links exceed it.
- `id` is the stable link identity and the token a prim carries. `number` is
  presentation only: it is assigned 1..count in emit order, matches the number
  painted on the rezzed prim, and matches the number on the media page.
- Today `controller.lsl` declares only `cLinkLabel = "label"` and
  `cLinkRef = "ref"` (lines 20 to 22) and reads no `id`, `number` or `count`.
  The updated controller must read all three; the payload ships them already,
  so old and new builds parse the same element and only the new build can
  count and identify options.
- Renumbering is positional and safe because the media page and the prim set
  are built from the same response. When a condition removes a link, the
  remaining links are renumbered 1..count and their ids do not change.
- No `<option>` and no `<questions>` element is emitted while links exist. The
  controller prefers link labels, and two sources for one list drift.
- End nodes emit `terminal="true"`, `count="0"` and no `<link>` children.
- Visible counters are emitted as `<counter name value out_of/>`. The
  controller ignores this block today; it exists for the media page and
  reporting.
- Assets are emitted in `order` ascending and `<id>` equals that order, so
  `assetIds` in the controller matches the authored sequence.
- `<session>` and `<sessionId>` carry the same client supplied session id.
- Legacy alias `GET /ariadne/api/node/{nodeId}` resolves against the current
  map.
- Missing node: HTTP 404, `<error code="404">node not found</error>`.
- Unknown or unpublished map: HTTP 404, `<error code="404">map not found</error>`.

`GET /ariadne/api/settings` returns `application/xml`, the same keys the
controller already parses from its notecard, so `config_load` needs no new
vocabulary:

```xml
<settings>
  <setting name="gQuickOption" value="TRUE"/>
  <setting name="maxOptions" value="9"/>
  <setting name="sessionTtlMinutes" value="60"/>
  <setting name="gMediaCh" value="-63342"/>
  <setting name="gPIVOTEChannel" value="687686"/>
  <setting name="textImageMode" value="off"/>
  <setting name="textImageWidth" value="1024"/>
  <setting name="textImageScale" value="medium"/>
  <setting name="textImageSeconds" value="6"/>
  <setting name="mediaBaseUrl" value="http://100.64.12.7:8080/ariadne"/>
</settings>
```

Text rendering keys, for the long text path (experiment 2026-11-30):

| key | values | default | meaning |
| --- | --- | --- | --- |
| `textImageMode` | `off`, `auto`, `always` | `off` | `off` keeps the 67 character refusal; `auto` renders text that does not fit; `always` renders every node |
| `textImageWidth` | `512`, `1024`, `2048` | `1024` | render canvas width in pixels; sharpness on a large face |
| `textImageScale` | `small`, `medium`, `large` | `medium` | point size as a fraction of width: 0.031, 0.039, 0.055 |
| `textImageSeconds` | `3` to `30` | `6` | dwell per page in the image |
| `mediaBaseUrl` | absolute `http` or `https` | empty | host the player fetches images from, no trailing slash |

`mediaBaseUrl` is fetched by the viewer's browser, not by the region host, so
`127.0.0.1` and `localhost` are refused when saved.

Rules: only known keys, never `gServicePwd` or any secret, and never a
rendering constant that the controller itself applies, such as the 67
character budget, which is compiled into `controller.lsl:862` and shown read
only. The `textImage*` keys are server side render knobs and are settings.
Values are typed by their key: boolean keys use `TRUE` and
`FALSE` uppercase, channel and face keys are integers, URL keys are absolute
http or https. A setting change never rewrites a published revision; existing
sessions keep the lifetime they started with.

Answer protocol:
- A rezzed prim reports `answer=<nodeId>:<linkId>` on channel 687686.
- The controller forwards `POST /ariadne/api/map/{slug}/session/{id}/select`
  with `{"linkId": 57}`. `{"number": 2}` is also accepted for chat commands
  and is resolved against the current response.
- A token whose node id is not the session's current node is stale and is
  refused with 409 `stale-answer`. This matters because prims outlive a node
  change by a few frames.
- A link id that is not on the current node, or whose condition now fails, is
  refused with 409. A number outside 1..count is refused with 422.

## 6. Approaches and the choice

A. Extend ariadne4j in place: JSON authoring API plus server rendered
   Thymeleaf UI. Fewest moving parts, weakest graph editor.
B. JSON authoring API in ariadne4j plus a static SPA built with Vite, served
   from `VERSE/src/ariadne/server/`. One deploy, real graph editor, Java side
   stays testable.
C. Run OLab4 and add a plugin. Brings PHP 8, Laravel, MySQL, a second auth
   system and a second deployment nobody maintains.

Chosen: B (decision D5).

## 7. Scope

In scope: maps, nodes, ordered links with ids and display numbers, dynamic
option prims, Ariadne assets, counters and conditional links, validation,
publish with immutable revisions and one global current map pointer, the XML
contract, sessions and traversal, in-world answer tokens, import of an OLab4
map export, three roles, one instance settings page with an export and an
HTTP settings endpoint for the controller.

Non goals: question banks and SJT scoring, reports UI, xAPI, real time multi
author collaboration, undo beyond one level, localisation, asset upload
(assets reference existing inventory names and UUIDs), generated text images
for long narrative (revisit only if the 67 character budget blocks a real
case; see D7).

## 8. Decisions

D1. One global current map pointer. `publish` makes a revision live for that
   map. `current` selects which published map the world serves, including the
   legacy `/api/node/{id}` alias. Changing `current` is a publisher action.
   Sessions pin `map_id` and `map_revision` at creation and keep being served
   from that pinned pair until they end or expire, even after the pointer moves.

D2. Three roles: `reader`, `editor`, `publisher`. Reader sees maps, nodes,
   previews and exports. Editor additionally creates and edits drafts.
   Publisher additionally publishes, rolls back, archives and switches the
   current map. The role is a name, not a flags column, because more roles are
   coming.

D3. Node text over the display budget is a hard error at save and publish.
   The budget is 67 characters after URL escaping, measured the way the
   controller measures it. The editor shows a live escaped length counter and
   the exact overflow. If authors later need long narrative, the controller
   must render a full text page instead of `dtext`; that is a new requirement,
   not a silent relaxation.

D4. Option prims are dynamic. On each node load the controller reads `count`
   from the response, despawns the previous set, rezzes `count` prims, and
   gives each prim exactly one answer token `answer=<nodeId>:<linkId>`. Prim
   numbers are 1..count and match the media page. The pre-bound
   `ariadne_link_assign` path remains only for test mode jumps.

D5. Approach B: JSON authoring API in ariadne4j plus a static SPA served by
   the same Spring application.

D6. Instance settings live in the web app. One settings page stores the
   runtime knobs per instance, keyed by the controller config names
   (`gQuickOption`, `gServiceURL`, `gMediaCh`, `gPIVOTEChannel`, ...), plus
   `maxOptions` and `sessionTtlMinutes`. Only a publisher edits them; editor
   may read non secret values; reader gets 403. The controller fetches
   `GET /ariadne/api/settings` at startup, so the notecard becomes a fallback
   and the page can export the same keys as a card. `gServicePwd` is write
   only: stored outside the repo, never returned, masked as `***`, omitted
   from the export. `maxOptions` defaults to 9 and is refused at 0 or above
   21; lowering it below a published node's visible link count is refused
   with 409 naming the map and node. Rendering constants baked into LSL stay
   read only on that page with their source line shown.

D7. The 67 character media page budget stands. Long narrative is not a
   setting and is not relaxed silently. If it becomes a real need, the path
   is a generated text image shown by the in-world viewer, which is a new
   feature with its own contract, not a number on this page.

D8. Scene is the eighth asset type, region scoped. Its value is an OAR file
   name (`*.oar` or `*.tgz`) with no in world target, because the scene loads
   on the region, not on an object. Operators keep snapshots in one folder
   named by `ARIADNE_OAR_DIR` (default `/home/rjodouin/Downloads/OPENSIM_ASSETS/OARS`), and
   every scene is capped by the `oarMaxMb` instance setting (default 80,
   bounds 1..10240). Each archive carries a preview image in the folder's
   `images/` subdir. In-world OAR load/save is deferred to a separate slice;
   Scene is authored the same way as every other asset type today.

## 9. Questions, answered

O1. `maxOptions` default 9. Confirmed. Bounded 1 to 20 in the settings page.
O2. Quick option is a setting, not a compile time choice. `gQuickOption`
   TRUE means a node with exactly one visible link answers it after the text
   is shown; FALSE means the player touches the single prim.
O3. Ceiling kept. See D7 for the image idea, parked as a non goal.

## 10. Feature files

- `features/01-editor-access.feature`
- `features/02-map-authoring.feature`
- `features/03-node-authoring.feature`
- `features/04-traversal-links.feature`
- `features/05-ariadne-assets.feature`
- `features/06-counters-and-conditions.feature`
- `features/07-validation-and-publish.feature`
- `features/08-runtime-xml-contract.feature`
- `features/09-session-traversal.feature`
- `features/10-in-world-option-prims.feature`
- `features/11-import-olab-map.feature`
- `features/12-editor-workspace.feature`
- `features/13-instance-settings.feature`
- `features/14-scene-assets.feature`

## 11. Validating this spec

```
python3 -m venv /tmp/gv
/tmp/gv/bin/pip install gherkin-official
cd docs/specs/ariadne-node-editor
/tmp/gv/bin/python scripts/validate-features.py
```

The script parses every feature with the official Gherkin parser, requires
exactly one Then block per scenario, rejects duplicate scenario names, and
rejects option numbers outside 1 to 9. It exits non zero on any problem.

## 12. Running against MongoDB

The authoring API runs on either store, selected by `ariadne.store`:

- `inmemory` (default) — `InMemoryMapStore`, no database, the only store the
  test suite uses.
- `mongo` — `MongoMapStore`, one document per map in the `ariadne_maps`
  collection and a single current-map document in `ariadne_current`.

The store contract is identical on both: the same typed `AuthoringException`
statuses (404 unknown slug/revision/node, 409 duplicate slug, 422 invalid
transition), link ids that are never reused, and a deep, frozen publish
snapshot. `ariadne.mongo.uri` defaults to `mongodb://127.0.0.1:27017/ariadne`,
so a local server needs no extra property.

```
# run the whole suite: green and Mongo-free (no client is built, no socket)
mvn -B -o test

# the one integration test, gated so the default suite never touches Mongo.
# It is skipped unless ARIADNE_MONGO_TEST=true; when selected it reports
# "Tests run: 1, Skipped: 1" without opening a socket.
mvn -B -o -Dtest=MongoMapStoreIT test
ARIADNE_MONGO_TEST=true mvn -B -o -Dtest=MongoMapStoreIT test   # real round trip

# run the authoring API against a real local MongoDB
ARIADNE_STORE=mongo mvn -B -o spring-boot:run
```

With the server up, a full authoring round trip over Mongo:

```
B=http://127.0.0.1:8080/ariadne
curl -sX POST "$B/api/authoring/maps" -H 'Content-Type: application/json' \
     -d '{"name":"Chest pain 101","summary":"A first aid scenario"}'
curl -sX POST "$B/api/authoring/maps/chest-pain-101/nodes" -H 'Content-Type: application/json' \
     -d '{"title":"Arrival","text":"Mr Bell, 58.","type":"START","x":0,"y":0}'
curl -sX POST "$B/api/authoring/maps/chest-pain-101/nodes" -H 'Content-Type: application/json' \
     -d '{"title":"Triage","text":"Take vitals.","type":"END","x":200,"y":0}'
curl -sX POST "$B/api/authoring/maps/chest-pain-101/nodes/1/links" -H 'Content-Type: application/json' \
     -d '{"toNodeId":2,"label":"Begin"}'
curl -sX POST "$B/api/authoring/maps/chest-pain-101/validate"
curl -sX POST "$B/api/authoring/maps/chest-pain-101/publish"
curl -sX POST "$B/api/authoring/current" -H 'Content-Type: application/json' \
     -d '{"slug":"chest-pain-101"}'
curl -s  "$B/api/map/chest-pain-101/node/1"        # the runtime node XML
```

The legacy eager `MongoClient` bean is `@Lazy`, and its mere presence makes
Spring Boot's `MongoAutoConfiguration` back off. Nothing injects a
`MongoClient`, so the bean is never built and no socket opens in the test
suite; the `mongo` store builds its own client from `ariadne.mongo.uri` only
when selected.


