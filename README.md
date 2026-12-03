# nosm-verse

Ariadne educational game engine ported from Second Life to OpenSimulator with
a MongoDB backend. Originally built as PIVOTE/Ariadne for Second Life, this
project modernizes the stack: Spring Boot 3 + Java 21 replaces the legacy
servlet/JSP backend, MongoDB replaces MySQL + Redis, and OpenSimulator
replaces the Second Life grid.

## The Authoring Editor

![Ariadne Asset Editor](docs/screenshots/ariadne-editor.png)

The Asset Editor is where maps are built. The left panel picks the map and the
node and shows four tabs: Nodes for the node list, Links for the outgoing
options, Assets for what the node hands out, and Settings for the map. A node
carries a title, rich text, a type (START, MIDDLE, END) and an optional
visit-once flag; Save node commits it.

The right pane is a 3D graph of the same map, shown here with the NCLEX post-op
calf pain scenario: the yellow sphere is the START node, blue are MIDDLE, red
are END, and the grey arrows are links. Each asset orbits its node as a small
sphere, coloured by asset type and labelled with the asset name (or the file the
value points at, for a Bundle or an unnamed Scene). The legend bottom right
covers the attachment kinds an asset can add to a node, including Scene (OAR)
and Bundle (IAR) archives.

## Architecture

```mermaid
graph LR
    subgraph OpenSim["OpenSimulator (port 9000/9001)"]
        direction TB
        Controller["Controller Prim<br/>controller.lsl"]
        Bracelet["Bracelet (worn)<br/>bracelet.lsl"]
        MediaRelay["Media Relay Prim<br/>media_relay.lsl"]
        RegBooth["Registration Booth<br/>regbooth.lsl"]
        LinkAssign["Link Assign Prims<br/>ariadne_link_assign.lsl"]
        BuildHelper["Build Helper<br/>buildHelper.lsl"]
    end

    subgraph Ariadne4j["Ariadne4j - Spring Boot 3 (port 8080)"]
        direction TB
        API["REST API<br/>/ariadne/api/node/{id}"]
        Users["Users Endpoint<br/>/ariadne/Users"]
        Static["Static Assets<br/>show.html, jQuery"]
    end

    subgraph MongoDB["MongoDB (port 27017)"]
        direction TB
        DB[("Database: ariadne")]
        Cases["cases"]
        Nodes["nodes"]
        Sessions["sessions (TTL)"]
        AssetTypes["assetTypes (26)"]
        AssetMappings["assetMappings"]
        UsersColl["users"]
    end

    Controller -->|"HTTP GET (XML)"| API
    RegBooth -->|"HTTP POST (register)"| Users
    API --> DB
    Users --> DB
    Static --> Controller

    Controller -->|"ch 603 (assets)"| Bracelet
    Controller -->|"ch -63342 (media URLs)"| MediaRelay
    Controller -->|"ch 687686 (options)"| LinkAssign
    RegBooth -->|"ch -8787 (signup)"| Controller
```

Three services work together:

1. **MongoDB** (port 27017) -- stores cases, nodes, sessions, asset types,
   asset mappings, and users. The sessions collection has a TTL index that
   auto-expires session documents after 1 hour.

2. **Ariadne4j** (port 8080, context path /ariadne) -- Spring Boot 3
   application serving the REST API that LSL scripts call via
   llHTTPRequest. Also serves static web assets (show.html, jQuery
   libraries) used for MOAP (Media on a Prim) display.

3. **OpenSimulator** (port 9000 HTTP, 9001 region) -- hosts the 3D virtual
   world where avatars interact with scripted objects. LSL scripts in prims
   make outbound HTTP calls to Ariadne4j to fetch nodes and deliver assets
   (chat messages, animations, sounds, inventory items, media URLs).

## Repository Structure

```
nosm-verse/
  plan.md                          # Full project plan (Phases 0-7)
  docs/
    in-world-setup-guide.md        # How to create OpenSim objects for LSL scripts
    screenshots/
      ariadne-editor.png           # Asset Editor with the NCLEX test map loaded
  scripts/
    start-ariadne.sh               # Start MongoDB, Ariadne4j, OpenSim
    stop-ariadne.sh                # Stop Ariadne4j and OpenSim
    backup-mongodb.sh              # MongoDB backup with 7-day retention
    load-test-maps.py              # Load or reload the three test maps
    lib/mongo.sh                   # "Is MongoDB up?" logic used by start-ariadne.sh
    tests/test-ensure-mongo.sh     # Tests for lib/mongo.sh (hermetic, no real Mongo)
  VERSE/
    src/
      ariadne/
        lsl/                       # 6 LSL scripts + config notecards
          controller.lsl           # Main controller (node traversal, asset dispatch)
          bracelet.lsl             # Wearable (animations, sounds, inventory)
          media_relay.lsl          # Parcel media display (images, video, web)
          regbooth.lsl             # Registration kiosk (user signup + bracelet giver)
          ariadne_link_assign.lsl  # Node-to-prim link assignment
          buildHelper.lsl          # HTTP database helper (legacy/builder)
          AriadneConfig.txt        # Sample pivotecontroller.cfg notecard contents
          AriadneXMLConfig.txt     # Sample feedparserconstants.cfg notecard contents
          ARIADNE_CONFIG.notecard  # OpenSim-specific backend config notecard
        server/                    # Static web assets served by Ariadne4j
          show.html                # MOAP display page (question text + options)
          *.js                     # jQuery, Google Maps, SL Map, XML parsers
          *.html                   # Asset editor, index pages
        db/
          ariadne_2009-11-09.sql    # Original SQL dump (26 asset types, source of truth)
          create.sql                # Original schema
      ariadne4j/
        pom.xml                    # Maven build (Spring Boot 3, Java 21, MongoDB driver)
        src/
          main/
            java/com/nosm/elearning/ariadne/
              AriadneApplication.java       # Spring Boot entry point
              AriadneMongoBackend.java      # MongoDB connection + data access
              controller/
                NodeController.java         # REST: /api/node/{id} -- returns XML node data
              service/
                NodeService.java            # Node fetching logic
                CaseService.java             # Case management
                AssetService.java            # Asset type lookup + mapping
                SessionService.java          # Session creation + TTL management
            resources/
              application.yml                # Server port, MongoDB URI, logging config
          test/
            java/com/nosm/elearning/ariadne/
              AriadneApplicationTests.java    # Spring Boot integration test
        target/
          ariadne4j-2.0.0.jar                 # Built JAR (gitignored)
        logs/
          ariadne-console.log                # Runtime log (gitignored)
      sl_dispatch/                            # Legacy ASP.NET dispatch handler (reference only)
```

## Prerequisites

- **Java 21** (OpenJDK or Temurin)
- **Maven 3.8+** (for building Ariadne4j)
- **MongoDB 6.0+** on localhost:27017 -- as a podman/docker container is
  simplest; this host runs it as the container `ariadne-mongo`:
  ```
  podman run -d --name ariadne-mongo -p 127.0.0.1:27017:27017 \
      -v ariadne-mongo-data:/data/db docker.io/library/mongo:7
  ```
- **OpenSimulator** (installed at ~/opensimulator/bin/)
- **.NET 8 SDK** (required by OpenSimulator)
- **OpenSim-compatible viewer** (Singularity, Firestorm, or Cool VL Viewer)

## Quick Start

1. Clone the repository:
   ```
   git clone https://github.com/sanchorelaxo/nosm-verse.git
   cd nosm-verse
   ```

2. Build Ariadne4j:
   ```
   cd VERSE/src/ariadne4j
   mvn clean package -DskipTests
   cd ../../..
   ```

3. Import the database (first time only):
   ```
   mongosh mongodb://localhost:27017/ariadne VERSE/src/ariadne/db/ariadne_2009-11-09.sql
   ```
   Or use mongorestore from a backup:
   ```
   mongorestore --db ariadne /backups/ariadne/<timestamp>/
   ```

4. Configure OpenSimulator:
   - Edit ~/opensimulator/bin/OpenSim.ini:
     ```
     [Network]
       OutboundDisallowForUserScriptsExcept = 127.0.0.1:8080
     ```
   - Edit ~/opensimulator/bin/config-include/osslDefaultEnable.ini:
     ```
     [OSSL]
       Allow_osAvatarPlayAnimation = true
       Allow_osAvatarStopAnimation = true
     ```

5. Start all services:
   ```
   ./scripts/start-ariadne.sh
   ```
   This checks MongoDB first (starting the `ariadne-mongo` podman container
   if it is stopped) and aborts cleanly if MongoDB cannot be reached, then
   starts Ariadne4j and OpenSimulator. It never prompts for a password.

6. Verify services are running:
   ```
   curl http://localhost:8080/ariadne/api/node/1?sessionId=test
   curl http://localhost:9000/simstatus/
   ```

7. Log into OpenSimulator with your viewer and create in-world objects.
   See docs/in-world-setup-guide.md for step-by-step instructions.

## Stopping Services

```
./scripts/stop-ariadne.sh
```

## MongoDB Backup

```
./scripts/backup-mongodb.sh
```

Backups are stored in /backups/ariadne/ with timestamps. The script uses
mongodump --gzip and retains 7 days of backups. Old backups are pruned
automatically.

Restore from backup:
```
mongorestore --gzip --db ariadne /backups/ariadne/<timestamp>/
```

## Test Maps

Four disposable maps live in `scripts/load-test-maps.py`, which is the source of
truth for their content: the NCLEX post-op calf pain scenario, the patient
anamnesis flow (exams, radiography, medication, status report), the scene swap
test, and the chest pain 101 skeleton. Load them into a running server:

```
./scripts/load-test-maps.py --list                    # what the server holds
./scripts/load-test-maps.py                           # add missing maps, publish
./scripts/load-test-maps.py --clear                   # delete these maps first
./scripts/load-test-maps.py --clear --current scene-swap-test
```

`--clear` deletes only the slugs defined in the script (a `$in` filter on
`slug`) through `podman exec <container> mongosh`, then loads them fresh. The
script is idempotent: a second run without `--clear` skips existing maps and
already published revisions. `chest-pain-101` is marked draft because its node
text is a placeholder, so it is loaded but never published.

## LSL Scripts

All scripts live in VERSE/src/ariadne/lsl/. See docs/in-world-setup-guide.md
for complete setup instructions.

### controller.lsl

The main controller script. Goes in a prim that avatars touch to start a
node traversal session. Reads two notecards from its inventory:

- **pivotecontroller.cfg** -- configuration parameters (backend URL, channels,
  display options). See AriadneConfig.txt for a sample.
- **feedparserconstants.cfg** -- XML tag name mappings for parsing API
  responses. See AriadneXMLConfig.txt for a sample.

When touched, the controller:

```mermaid
sequenceDiagram
    participant Avatar
    participant Controller as Controller Prim
    participant API as Ariadne4j API
    participant Mongo as MongoDB
    participant Bracelet as Bracelet (ch 603)
    participant Media as Media Relay (ch -63342)

    Avatar->>Controller: Touch
    Controller->>Controller: Generate session ID (MD5)
    Controller->>API: GET /api/node/1?sessionId=<id>
    API->>Mongo: Query nodes + assets
    Mongo-->>API: Node data + assets
    API-->>Controller: XML response (title, content, questions, assets)
    Controller->>Controller: Parse XML, extract assets
    Controller->>Bracelet: ch 603: avatar~SLAnimation~name~value
    Bracelet->>Avatar: osAvatarPlayAnimation()
    Controller->>Media: ch -63342: media URL
    Media->>Media: llParcelMediaCommandList()
    Controller->>Controller: Set MOAP face 0 (show.html?doptions=...)
    Avatar->>Controller: Click option button
    Controller->>API: GET /api/node/<next>?sessionId=<id>
    API-->>Controller: Next node XML
    Note over Controller,Bracelet: Repeat asset dispatch for each node
```

### bracelet.lsl

Worn by the avatar (attach to left hand). Listens on channel 603 for asset
commands from the controller. Handles:
- SLAnimation: plays/stops animations via osAvatarPlayAnimation (OSSL)
- SLSound: plays sound by UUID via llTriggerSound
- SLObject/SLClothing/SLBodypart/SLHud/SLPackage/SLLandmark/SLTexture/SLNotecard:
  gives inventory items to the avatar via llGiveInventory
- SLAction: moves the avatar to a target position
- SLParticleSystem: fires a short particle burst from the attachment

Inventory items are checked with llGetInventoryType before they are given, so
a missing Content-tab item produces an IM naming it instead of a silent no-op.
HUD and crate items keep their `hud <name>` and `crate <name>` prefixes.

Requires OSSL functions osAvatarPlayAnimation and osAvatarStopAnimation
to be enabled in osslDefaultEnable.ini.

The bracelet is also the authoritative in-world session state store: it holds
the active (session id, node id, user) triple, answers BQ| / BS| / BW| queries
and writes on channel -687687, and clears itself on reset/hardreset so a
re-entry rebuilds state instead of reviving a stale session.

### media_relay.lsl

Displays images, videos, and web pages on parcel media. Listens on channel
-63342 for URLs from the controller. Auto-detects media type from the URL
extension and sets parcel media via llParcelMediaCommandList. The prim must
be owned by the parcel owner for parcel media commands to work.

### regbooth.lsl

Registration kiosk. When touched, sends a registration request to
Ariadne4j's Users endpoint. If the server responds "ENLISTED", gives the
toucher a bracelet object from its inventory. Requires a bracelet object
named "nossum regional hospital bracelet 0.4" in its Content tab (or update
the name in the script's llGiveInventory call).

### ariadne_link_assign.lsl

Assigns node IDs to prims via channel -9898. When the controller sends
"set <primName>:<nodeId>", the matching prim switches to active state.
When touched, it sends "node=<nodeId>" on channel 687686 to trigger the
controller to fetch that node.

### buildHelper.lsl

Legacy HTTP database helper. Provides save/load/delete operations via
link messages. Uses an external HTTP endpoint (HTTPDB_URL). Not required
for standard operation but useful for builder workflows.

## Configuration

### Ariadne4j (application.yml / application.properties)

| Setting | Default | Description |
|---------|---------|-------------|
| server.port | 8080 | HTTP port for the REST API |
| server.servlet.context-path | /ariadne | URL context path |
| ariadne.store | mongo | Store backend: mongo (real data) or inmemory (tests only) |
| ariadne.mongo.uri | mongodb://127.0.0.1:27017/ariadne | MongoDB connection string |
| ariadne.oar.dir | ~/Downloads/OPENSIM_ASSETS/OARS | Directory for scene OAR archives (*.oar / *.tgz) |
| ariadne.assets.dir | ~/Downloads/OPENSIM_ASSETS | Asset library root: one subdirectory per asset type |
| ariadne.session.ttl-hours | 1 | Session expiration (hours) |
| ariadne.session.max-concurrent | 1000 | Max concurrent sessions |
| opensim.console.url | http://127.0.0.1:9000 | OpenSimulator REST console base URL |
| opensim.console.user / .pass | (blank) | Console credentials; never committed (see below) |
| spring.web.resources.static-locations | file:.../VERSE/src/ariadne/server/ | Static web assets |

`ariadne.oar.dir` points at the `OARS` folder inside the local corpus at
`~/Downloads/OPENSIM_ASSETS/`. `ariadne.assets.dir` is the corpus root itself;
the asset editor's library picker lists one folder per Ariadne asset type from
there. Both are only defaults: the live values are the `assetsDir` key on
`/settings.html`, which is seeded from `ariadne.assets.dir` at startup and wins
once an operator edits it (blank falls back to the property). A folder that does
not exist is refused at save time, so a typo cannot leave the picker silently
empty.

The corpus is organised by Ariadne asset type, and the folder name is the rule:
any subdirectory of `ariadne.assets.dir` whose name starts with `SL` or `VPD` is
an asset type (`SLAnimation/`, `SLBodypart/`, `SLClothing/`, `SLHud/`,
`SLLandmark/`, `SLNotecard/`, `SLObject/`, `SLPackage/`, `SLSound/`,
`SLTexture/`, `VPDImage/`, `VPDMedia/`). Bracelet content has one obvious home
per type and no list of allowed folders needs keeping. The import staging folder
(`_inbox/`), the archive folders (`OARS/`, `IARS/`) and loose files carry no
prefix, so the picker never offers them. Three types have no folder and live only
at runtime: `VPDText` (text an author types), `Scene` (an OAR) and `Bundle` (an
IAR). `README.md` in the corpus folder documents the naming rules, and
`DLC_DUPLICATES.txt` lists the Outworldz DLC archives already present.

`GET /api/authoring/asset-types` returns that list (`name`, `hasFolder`,
`family`) in the order the editor shows it. A prefix folder with nothing to pick
(empty, or carrying only its `images/` previews) is left out, so a type is
offered exactly when opening it shows something to choose, and the picker names
each type plainly: `VPDText`, `Scene` and `Bundle` are ordinary choices, not
annotated ones. The asset-type selector and the 3D legend both read this list, so
a corpus folder added tomorrow appears in both with no code change, and the map
stores accept every type it yields.

Every type folder has an `images/` subfolder holding one preview per entry,
named after the entry's stem: `SLObject/67P.dae` pairs with
`SLObject/images/67P.jpg`. `GET /api/authoring/asset-library?type=<TYPE>`
returns each entry's `preview` file name and
`GET /api/authoring/asset-image?type=<TYPE>&name=<entry>` serves the bytes,
404 when there is no preview and 400 for an unknown type. Neither path leaves
the type folder. `IMAGES_MISSING.txt` lists the assets that have no preview
upstream; dropping a correctly named image into `images/` fills it in with no
restart.

The OpenSimulator REST console is authenticated against the ConsoleUser /
ConsolePass under [Network] in OpenSim.ini. Ariadne4j reads
opensim.console.user / opensim.console.pass, which must be supplied at launch
as JVM system properties (env-var relaxed binding does not reach the @Value
placeholders in this build):

    ARIADNE_STORE=mongo \
    java -Dopensim.console.user=<user> -Dopensim.console.pass=<pass> \
      -jar target/ariadne4j-2.0.0.jar

Never put the real credentials in application.properties. Leaving them blank
turns every scene/OAR load into a 401, surfaced by the API as a 502 with the
credential cause in the response body.

### OpenSimulator

| File | Setting | Value |
|------|---------|-------|
| OpenSim.ini | OutboundDisallowForUserScriptsExcept | 127.0.0.1:8080 |
| osslDefaultEnable.ini | Allow_osAvatarPlayAnimation | true |
| osslDefaultEnable.ini | Allow_osAvatarStopAnimation | true |
| Regions.ini | Region name | Ariadne Test Region |

### In-World Notecards

The controller prim requires two notecards in its Content tab:

**pivotecontroller.cfg** (see AriadneConfig.txt for full sample):
```
gServiceURL=http://127.0.0.1:8080/ariadne/api/node
gQSParserPageURL=http://127.0.0.1:8080/ariadne/show.html
gPIVOTEChannel=687686
gMediaCh=-63342
gQuickStart=TRUE
gShowHUD=TRUE
gShowObjects=TRUE
```

**feedparserconstants.cfg** (see AriadneXMLConfig.txt for full sample):
```
xmlset.Node=node
xmllabel.NodeId=id
xmllabel.NodeTitle=title
xmllabel.NodeContent=content
xmlset.Asset=asset
xmllabel.AssetType=type
xmllabel.AssetName=name
```

## API Endpoints

| Method | Path | Description |
|--------|------|-------------|
| GET | /ariadne/api/node/{id} | Fetch node by ID (returns XML with title, content, questions, assets) |
| GET | /ariadne/api/node/{id}?sessionId={id} | Fetch node with session tracking |
| POST | /ariadne/Users?action=register&aKey={key}&av={name} | Register a new user |
| GET | /ariadne/show.html | MOAP display page (static, serves question UI) |
| POST | /ariadne/api/scene/load | Load a scene OAR into the region: {"filename":"...","displace":false} |
| POST | /ariadne/api/scene/unload | Remove a scene's objects by archive: {"filename":"..."} |

Scene loads merge onto the region by default; set displace:true to clear the
region first (holodeck swap). A load for the same OAR filename is ignored for
10 seconds after the previous one, so a controller that reboots right after a
swap does not re-trigger the load in a loop.

### Example API Response (Node 1)

```
curl "http://localhost:8080/ariadne/api/node/1?sessionId=test123"
```

Returns XML:
```xml
<node>
  <id>1</id>
  <title>Welcome to Ariadne</title>
  <content>This is the start of your journey through the Ariadne system.</content>
  <questions>
    <question>
      <text>What would you like to do?</text>
      <option>Continue</option>
      <option>Exit</option>
    </question>
  </questions>
  <assets>
    <asset>
      <type>SLChat</type>
      <name>welcome_message</name>
      <value>Welcome to Ariadne! You are now in the test region.</value>
    </asset>
    <asset>
      <type>SLAnimation</type>
      <name>welcome_animation</name>
      <value>clap</value>
    </asset>
    <asset>
      <type>SLSound</type>
      <name>test_sound</name>
      <value>ed124764-705d-d497-167a-182cd9fa2e6c</value>
    </asset>
  </assets>
</node>
```

## Asset Types

The authoring editor also attaches two archive asset types that the runtime
hands to the scene loader rather than to an LSL script: `Scene` (an OAR
archive from `ariadne.oar.dir`) and `Bundle` (an IAR archive from
`ariadne.iars.dir`). Both are validated on write and capped by `oarMaxMb` and
`iarMaxMb`.

The type an author picks in the editor comes from the corpus rule above, not
from the table below. This table is the runtime handler catalogue: what each
legacy type does once content of that type reaches an LSL script.

26 legacy asset types are defined in the database, carried over from the
original SQL dump. Each type maps to a specific LSL handling behavior:

| Type | Handled By | Behavior |
|------|-----------|----------|
| SLChat | Controller | Displays message in local chat |
| SLAnimation | Bracelet | Plays animation via osAvatarPlayAnimation |
| SLSound | Bracelet | Plays sound via llTriggerSound (UUID) |
| SLObject | Bracelet | Gives inventory object via llGiveInventory |
| SLClothing | Bracelet | Gives clothing item to avatar |
| SLBodypart | Bracelet | Gives body part to avatar |
| SLHud | Bracelet | Gives HUD attachment to avatar |
| SLPackage | Bracelet | Gives crate/package to avatar |
| SLLandmark | Bracelet | Gives landmark to avatar |
| SLTexture | Bracelet | Gives texture to avatar |
| SLNotecard | Bracelet | Gives notecard to avatar |
| SLIM | Controller | Sends instant message to avatar |
| SLAction | Bracelet | Moves avatar to target position |
| VPDImage | Media Relay | Displays image on parcel media |
| VPDMedia | Media Relay | Displays video on parcel media |
| SLAudio | Media Relay | Plays audio on parcel media |
| SLParticleSystem | Bracelet | Triggers particle effect |
| SLGoogleAPIImage | Media Relay | Displays Google Maps image |
| SLGoogleAPIHTML | Media Relay | Displays Google Maps HTML |
| SLAmazonMapImage | Media Relay | Displays Amazon map image |
| VPDText | Controller | Displays text content |
| VPMannequin | -- | Mannequin display (not yet implemented) |
| SLMove | Bracelet | Movement command |
| SLExtFeedObject | Bracelet | External feed object |
| SLInnerSequence | -- | Inner sequence (not yet implemented) |
| SLSnapshot | -- | Snapshot display (not yet implemented) |

## Communication Channels

| Channel | Constant | Scripts | Purpose |
|---------|----------|---------|---------|
| 687686 | gPIVOTEChannel | Controller, Link Assign | Options, node selections |
| -63342 | gMediaCh | Controller, Media Relay | Media URLs |
| 603 | gPlayerTrackingObjChannel | Controller, Bracelet | Asset delivery |
| -8787 | gSignupObjChannel | Reg Booth, Controller | Player signup |
| 9993 | gHolodeckChatChannel | Controller | Holodeck scene status |
| -9993 | gHolodeckAPIChannel | Controller | Holodeck API |
| -9898 | mvpch | Link Assign | Link assignment messages |
| -687687 | gBraceletStateChannel | Bracelet, Controller | Session state store (BQ/BS/BW) |
| 8793 | button_channel | Reg Booth | Registration dialog buttons |

## Testing

Integration tests verify the full stack:

```
# Verify Ariadne4j API
curl http://localhost:8080/ariadne/api/node/1?sessionId=test
curl http://localhost:8080/ariadne/api/node/2?sessionId=test
curl http://localhost:8080/ariadne/api/node/3?sessionId=test
curl -o /dev/null -w "%{http_code}" http://localhost:8080/ariadne/api/node/9999
# Should return 404 for non-existent node

# Verify MongoDB
mongosh mongodb://localhost:27017/ariadne --quiet --eval \
  "JSON.stringify({collections: db.getCollectionNames().sort(), counts: {assetTypes: db.assetTypes.countDocuments(), nodes: db.nodes.countDocuments(), cases: db.cases.countDocuments(), users: db.users.countDocuments(), assetMappings: db.assetMappings.countDocuments()}})"

# Verify OpenSimulator
curl http://localhost:9000/simstatus/
# Should return "OK"
```

## Logs

| Service | Log File |
|---------|----------|
| Ariadne4j app | VERSE/src/ariadne4j/logs/ariadne.log |
| Ariadne4j requests | VERSE/src/ariadne4j/logs/access.<date>.log |
| OpenSimulator | ~/opensimulator/bin/opensim-console.log |
| MongoDB | `podman logs ariadne-mongo` |

## Project History

This project originated as PIVOTE (Personal Interactive Virtual Training
Environment), an educational game engine built for Second Life by the
Northern Ontario School of Medicine. The original stack used:

- MySQL for structured data (cases, nodes, asset types)
- Redis for session caching
- JSP/Servlet backend on Tomcat
- Second Life as the virtual world platform

The OpenSim migration (this branch) replaces all of those with:

- MongoDB (replaces MySQL + Redis with a single unified database)
- Spring Boot 3 + Java 21 (replaces JSP/Servlet on Tomcat)
- OpenSimulator (replaces Second Life, self-hosted)

## License

This project is based on the Ariadne/PIVOTE educational game engine.
See the original project for licensing details.

## Further Reading

- [In-World Setup Guide](docs/in-world-setup-guide.md) -- How to create
  OpenSim objects and configure LSL scripts
- [Project Plan](plan.md) -- Full implementation plan (Phases 0-7)
- [OpenSimulator LSL Reference](http://opensimulator.org/wiki/LSL_Status/Functions)
- [OSSL Wiki](https://www.ossl.wiki/)
- [Second Life LSL Portal](https://wiki.secondlife.com/wiki/LSL_Portal)
