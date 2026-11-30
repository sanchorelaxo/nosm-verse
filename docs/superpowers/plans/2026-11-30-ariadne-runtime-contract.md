# Ariadne Runtime Contract and Instance Settings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the Ariadne backend emit the node XML the in-world controller can actually parse, and serve the instance settings over HTTP, including the five text-image render keys with validated writes, with a test suite that runs in seconds without MongoDB.

**Revised 2026-11-30:** tasks 4 and 5 gained the text-image render settings after the experiment in `docs/specs/ariadne-node-editor/experiments/2026-11-30-text-as-image.md` measured the alternative to the 67 character budget. `textImageMode` defaults to `off`, so nothing about the XML contract changes in this slice.

**Architecture:** A small runtime layer (`runtime` package) turns a stored map into an immutable `NodeView`, and one writer renders it as the XML contract. A `NodeLibrary` port hides where maps live, so slice 1 can ship a JSON-file adapter and slice 2 can add the Mongo/published-revision adapter without touching the writer or the controllers. Settings are a second, independent port with the same shape: defaults from the controller source, a JSON-file store, one XML writer. The proof that the XML is right is a test-scope mirror of the controller's real flat parser (`controller.lsl:410-495`), not a human reading tags.

**Tech Stack:** Java 21 (release 21 on JDK 25), Spring Boot 3.2.0, Spring MVC, Jackson databind, JUnit 5 + AssertJ + MockMvc, Maven 3.9.12.

**Spec:** `/home/rjodouin/Documents/git/nosm-verse/docs/specs/ariadne-node-editor/README.md` and the 13 feature files beside it. Slice 1 implements `08-runtime-xml-contract` (minus session state and conditions), `13-instance-settings` (read side plus validated writes for the five text-image keys), and the legacy-path scenario at the end of `08`.

## Verified starting state (read this before task 1)

Measured on 2026-11-30, not assumed:

    cd /home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j
    mvn -B -o test-compile      -> BUILD SUCCESS (deps already cached)
    mvn -B test                 -> BUILD FAILURE, Tests run: 9, Failures: 8

- Eight failures are `Status expected:<200> but was:<404>` because `AriadneApplicationTests` requests `/ariadne/api/node/...` and MockMvc does not apply `server.servlet.context-path`. With the prefix removed the same tests return 500, because `AriadneMongoBackend.database` is null without a live Mongo, and each such call waits out a 30 s server-selection timeout (that run took 181 s for 9 tests).
- `testSubmitAnswerXMLFormat` issues a GET against a `@PostMapping` (405), `testMissingSessionId` expects a 400 the code never returns, `testCORSHeaders` expects a header MockMvc only sends when the request carries `Origin`.
- The single passing test, `testNodeNotFound`, passes for the wrong reason: everything 404s.
- Conclusion: the current suite proves nothing. Task 1 replaces it before any new behaviour is written.

Two facts from `VERSE/src/ariadne/lsl/controller.lsl` that drive every task below:

1. The parser is flat and attribute driven (`:410-495`). It splits the body on `"/>`, `/>`, `<`, `>`, `\n`; the "element" is the text before the first space in a chunk; attributes are read as `name="value"` pairs from the rest of the chunk. There is no depth tracking, so `<links count="3" max="9">` is seen as element `links` with two attributes, and `<link id="57" ... />` as element `link` with its attributes. Link `label` and `ref` are the only link attributes it collects today (`:455-463`).
2. Assets are the exception: `parseAssets` (`:352-405`) scans for the literal `<asset>` block and reads child `<id>`, `<type>`, `<name>`, `<value>`, `<target>`. `parseFeed` also runs, and ignores an `<asset>` tag with no attributes. So assets must be emitted as child elements, and links as attributes. Feature 08 says exactly that, and now the code agrees with it.

## Global Constraints

- Java release 21, Spring Boot 3.2.0. Do not bump either in this slice.
- No test may contact MongoDB, and no test may take more than a second on its own. The whole suite must finish under 30 s on this machine.
- Production code lives under `VERSE/src/ariadne4j/src/main/java/com/nosm/elearning/ariadne/`. Tests mirror it under `src/test/java`.
- Every response is `application/xml;charset=UTF-8` and starts with `<?xml version="1.0" encoding="UTF-8"?>`.
- Root element of a served node is `node` with an `id` attribute. Root element of an error is `error` with a `code` attribute and the message as element text.
- Link display numbers are assigned by the server as 1..n at render time. Nothing in the model carries a number.
- `max` comes from instance settings (`maxOptions`, default 9), never from the map.
- The 67 character budget is not a setting. `controller.lsl:859-864` compiles it in with `llGetSubString(llEscapeURL(localtext), 0, 66)`, so `PUT /api/settings/textBudget` answers 405 and no stored value can change it.
- A settings write applies completely or not at all: validate the value first, then persist the whole document to a temporary file and move it into place.
- `mediaBaseUrl` is fetched by the player's browser, not by the region host, so loopback hosts (`127.0.0.1`, `localhost`, `::1`, `0.0.0.0`) are refused with 422.
- Attribute values that end a tag are followed by one space before `/>`, because the LSL parser splits on `" `.
- Text content is XML escaped for `&`, `<`, `>`, `"`, `'` in that order, once.
- Secrets (`gServicePwd`, `gServiceUID`) are never serialised, never logged, never tested with a value copied from `C.java`.
- English only in code, comments, commit messages and docs. ASCII only in file names.
- Commit after each task: `git add -A && git commit -m "<type>(contract): <what>"`.

## Review Focus

Inputs and conditions the spec implies but no task's tests would otherwise cover, most likely first. Each one gets a test in the task named after it.

1. **Author text that looks like markup.** Node content containing `&`, `<`, or the literal words `link label="x"` must not create phantom options. Task 3 pins that the mirror parser finds exactly the links the writer emitted.
2. **A node with zero links.** `<links count="0" max="9" />` must not read as a link with an empty label, and must not make the controller reuse the previous set. Task 4 covers rendering, task 3 covers parsing.
3. **Numbers after a filter.** Removing any link must renumber the rest 1..n with no gap, because the prim number and the media page number come from the same list. Task 2 covers this by construction (OptionLink has no number field) and asserts it.
4. **A secret stored by an older build.** A settings file that still contains `gServicePwd` must not leak it into `/api/settings`, nor into the log. Task 5 covers it.
5. **A settings write that would break the display.** A `mediaBaseUrl` pointing at the server's own loopback, or a width outside the three supported sizes, produces a media face that never loads and an author who sees a blank prim. Task 4 pins the rules as pure functions; task 5 pins the status codes and that a refused write changes nothing.
6. **Missing or partial data files.** A missing `catalog.json` or a map with no `current` must fail with a clear error at startup or at request time, not a null pointer. Task 6 covers the map-not-found path, task 7 the legacy path with no current map.

---

## File Structure

    src/main/java/com/nosm/elearning/ariadne/
      runtime/
        OptionLink.java            record (id, targetRef, label)
        AriadneAsset.java          record (id, type, name, value, target)
        NodeView.java              record, one node as served
        NodeXmlWriter.java         NodeView -> contract XML, and the error document
        NodeLibrary.java           port: publishedNode(slug,id), currentMapSlug()
        MapCatalog.java            reads the JSON catalog into records
        JsonNodeLibrary.java       NodeLibrary over a MapCatalog
        NodeContractController.java  GET /api/map/{slug}/node/{id}, GET /api/node/{id}
      settings/
        InstanceSettings.java      record over a key-value map with typed accessors
        SettingsDefaults.java      the whitelist keys, controller defaults first
        SettingsRules.java         accepted values for the five text-image keys
        SettingsStore.java         port: load(), save()
        JsonFileSettingsStore.java SettingsStore over a JSON file, atomic write
        SettingsXmlWriter.java     InstanceSettings -> <settings>
        SettingsController.java    GET /api/settings, PUT /api/settings/{key}
        SettingsConfiguration.java the one SettingsStore bean, file path from config
    src/main/resources/
      demo/catalog.json            seed map used for the manual curl check
      application.yml              two new keys: ariadne.catalog.file, ariadne.settings.file
    src/test/java/com/nosm/elearning/ariadne/
      HealthContractTest.java      suite still boots and answers, no Mongo
      runtime/NodeXmlWriterTest.java
      runtime/LslFlatParser.java   test-scope mirror of controller.lsl:410-495
      runtime/LslContractTest.java
      runtime/NodeContractControllerTest.java
      settings/SettingsDefaultsTest.java
      settings/SettingsRulesTest.java
      settings/SettingsXmlWriterTest.java
      settings/SettingsControllerTest.java
      resources/catalog-test.json, settings-test.json

Deleted: `src/test/java/com/nosm/elearning/ariadne/AriadneApplicationTests.java`.

Not touched in this slice: `AriadneMongoBackend`, `NodeService`, `NodeController`, `CaseService`, `SessionService`, `AssetService`. They keep compiling and stay reachable; slice 2 replaces them behind the ports.

---

### Task 1: A suite that boots without MongoDB

**Files:**
- Delete: `src/test/java/com/nosm/elearning/ariadne/AriadneApplicationTests.java`
- Create: `src/test/java/com/nosm/elearning/ariadne/HealthContractTest.java`

**Interfaces:**
- Consumes: nothing.
- Produces: a green baseline. Every later task appends to this suite; `mvn -B -o test` is the command from here on.

- [ ] **Step 1: Record the red baseline**

Run: `cd /home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j && mvn -B test`
Expected today: `Tests run: 9, Failures: 8`, each of the eight a 404 from a `/ariadne/...` path. Keep this output; it is the "before".

- [ ] **Step 2: Delete the test that asserts behaviour nobody wrote**

Run: `git rm src/test/java/com/nosm/elearning/ariadne/AriadneApplicationTests.java`

It tests a 400 on a missing session id (never implemented), a GET on a POST mapping, and XML shapes (`<questions>`, `<option>`) the controller does not read. Those assertions are replaced by tasks 2 to 8.

- [ ] **Step 3: Write the boot test**

```java
package com.nosm.elearning.ariadne;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HealthContractTest {

    @Autowired
    MockMvc mvc;

    @Test
    void health_answers_on_the_mapping_without_the_context_prefix() throws Exception {
        mvc.perform(get("/api/node/health"))
           .andExpect(status().isOk())
           .andExpect(content().string("Ariadne backend is running"));
    }

    @Test
    void health_allows_a_cross_origin_caller() throws Exception {
        mvc.perform(get("/api/node/health").header("Origin", "http://opensim.example:9000"))
           .andExpect(status().isOk())
           .andExpect(header().string("Access-Control-Allow-Origin", "*"));
    }
}
```

- [ ] **Step 4: Run it**

Run: `mvn -B -o -Dtest=HealthContractTest test`
Expected: `Tests run: 2, Failures: 0`. If the first test 404s, the environment differs from the measurement above; stop and report the response body rather than editing the path.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "test(contract): replace the broken suite with a boot test that needs no Mongo"
```

---

### Task 2: The node writer renders the contract

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/OptionLink.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/AriadneAsset.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeView.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeXmlWriter.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/runtime/NodeXmlWriterTest.java`

**Interfaces:**
- Consumes: nothing.
- Produces: `record OptionLink(int id, int targetRef, String label)`, `record AriadneAsset(int id, String type, String name, String value, String target)`, `record NodeView(int nodeId, String label, String title, String content, boolean terminal, List<OptionLink> links, List<AriadneAsset> assets)`, `String NodeXmlWriter.toXml(NodeView view, String sessionId, int maxOptions)`, `@Component` on the writer.

- [ ] **Step 1: Write the failing test**

```java
package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.List;

import org.xml.sax.InputSource;
import static org.assertj.core.api.Assertions.assertThat;

class NodeXmlWriterTest {

    private final NodeXmlWriter writer = new NodeXmlWriter();

    private static NodeView chestPainNode(String content) {
        return new NodeView(12, "Chest pain", "Mr Bell", content, false,
            List.of(new OptionLink(57, 13, "Ask about radiation"),
                    new OptionLink(58, 14, "Start oxygen"),
                    new OptionLink(61, 15, "Order ECG")),
            List.of(new AriadneAsset(1, "SLAnimation", "clutch_chest",
                    "http://example.org/sl/chest.bvh", "a1b2c3d4")));
    }

    private static Document parse(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    @Test
    void root_carries_the_node_id_label_and_terminal_flag() throws Exception {
        Element root = parse(writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9))
                .getDocumentElement();
        assertThat(root.getTagName()).isEqualTo("node");
        assertThat(root.getAttribute("id")).isEqualTo("12");
        assertThat(root.getAttribute("label")).isEqualTo("Chest pain");
        assertThat(root.getAttribute("terminal")).isEqualTo("false");
    }

    @Test
    void links_declare_count_max_and_one_entry_per_link_in_ascending_number() throws Exception {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        Element links = (Element) parse(xml).getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("3");
        assertThat(links.getAttribute("max")).isEqualTo("9");

        NodeList link = links.getElementsByTagName("link");
        assertThat(link.getLength()).isEqualTo(3);
        for (int i = 0; i < 3; i++) {
            assertThat(((Element) link.item(i)).getAttribute("number")).isEqualTo(String.valueOf(i + 1));
        }
        Element second = (Element) link.item(1);
        assertThat(second.getAttribute("id")).isEqualTo("58");
        assertThat(second.getAttribute("ref")).isEqualTo("14");
        assertThat(second.getAttribute("label")).isEqualTo("Start oxygen");
    }

    @Test
    void the_last_attribute_is_followed_by_a_space_before_the_self_closing_slash() {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        assertThat(xml).contains("label=\"Order ECG\" />");
    }

    @Test
    void session_is_echoed_as_element_and_as_legacy_sessionid() throws Exception {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        Document doc = parse(xml);
        Element session = (Element) doc.getElementsByTagName("session").item(0);
        assertThat(session.getAttribute("id")).isEqualTo("9f2c41");
        assertThat(session.getAttribute("type")).isEqualTo("OL");
        assertThat(doc.getElementsByTagName("sessionId").item(0).getTextContent()).isEqualTo("9f2c41");
    }

    @Test
    void assets_are_blocks_with_child_elements_in_authoring_order() throws Exception {
        Document doc = parse(writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9));
        Element asset = (Element) doc.getElementsByTagName("asset").item(0);
        assertThat(asset.getElementsByTagName("id").item(0).getTextContent()).isEqualTo("1");
        assertThat(asset.getElementsByTagName("type").item(0).getTextContent()).isEqualTo("SLAnimation");
        assertThat(asset.getElementsByTagName("name").item(0).getTextContent()).isEqualTo("clutch_chest");
        assertThat(asset.getElementsByTagName("value").item(0).getTextContent())
                .isEqualTo("http://example.org/sl/chest.bvh");
        assertThat(asset.getElementsByTagName("target").item(0).getTextContent()).isEqualTo("a1b2c3d4");
    }

    @Test
    void special_characters_are_escaped_once_and_parsed_back_unchanged() throws Exception {
        String content = "BP < 90 & falling \"fast\" it's bad";
        String xml = writer.toXml(chestPainNode(content), "9f2c41", 9);
        assertThat(xml).contains("&lt;").contains("&amp;");
        assertThat(parse(xml).getElementsByTagName("content").item(0).getTextContent())
                .isEqualTo(content);
    }

    @Test
    void an_end_node_has_count_zero_and_no_link_children() throws Exception {
        NodeView end = new NodeView(28, "Outcome", "Outcome", "The patient stabilises.", true,
                List.of(), List.of());
        Document doc = parse(writer.toXml(end, "9f2c41", 9));
        assertThat(doc.getDocumentElement().getAttribute("terminal")).isEqualTo("true");
        Element links = (Element) doc.getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("0");
        assertThat(links.getElementsByTagName("link").getLength()).isZero();
    }

    @Test
    void removing_a_link_renumbers_the_rest_without_a_gap() throws Exception {
        NodeView filtered = new NodeView(12, "Chest pain", "Mr Bell", "x", false,
                List.of(new OptionLink(58, 14, "Start oxygen"),
                        new OptionLink(61, 15, "Order ECG")),
                List.of());
        Element links = (Element) parse(writer.toXml(filtered, "9f2c41", 9))
                .getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("2");
        assertThat(((Element) links.getElementsByTagName("link").item(0)).getAttribute("number")).isEqualTo("1");
        assertThat(((Element) links.getElementsByTagName("link").item(1)).getAttribute("number")).isEqualTo("2");
        assertThat(((Element) links.getElementsByTagName("link").item(1)).getAttribute("id")).isEqualTo("61");
    }

    @Test
    void an_error_document_uses_the_error_root_and_a_code() throws Exception {
        Element root = parse(NodeXmlWriter.error(404, "node not found")).getDocumentElement();
        assertThat(root.getTagName()).isEqualTo("error");
        assertThat(root.getAttribute("code")).isEqualTo("404");
        assertThat(root.getTextContent()).isEqualTo("node not found");
    }
}
```

- [ ] **Step 2: Run it and confirm it fails to compile**

Run: `mvn -B -o -Dtest=NodeXmlWriterTest test`
Expected: `cannot find symbol` for `NodeXmlWriter`, `NodeView`, `OptionLink`, `AriadneAsset`.

- [ ] **Step 3: Write the records**

```java
package com.nosm.elearning.ariadne.runtime;

public record OptionLink(int id, int targetRef, String label) {}
```

```java
package com.nosm.elearning.ariadne.runtime;

public record AriadneAsset(int id, String type, String name, String value, String target) {}
```

```java
package com.nosm.elearning.ariadne.runtime;

import java.util.List;

public record NodeView(int nodeId, String label, String title, String content,
                       boolean terminal, List<OptionLink> links, List<AriadneAsset> assets) {}
```

- [ ] **Step 4: Write the writer**

`toXml` emits, in this order: the declaration, `<node id label terminal>`, `<session id type="OL" />`, `<title>`, `<content>`, `<links count max>` with one `<link ... />` per link numbered 1..n, `<assets>` with one `<asset>` block per asset, `</assets>`, `<sessionId>`, `</node>`. Two-space indent per level. Booleans print as the lowercase words `true` / `false`.

`error(int code, String text)` emits the declaration, `<error code="404">node not found</error>`.

Private `escape(String)` replaces `&` first, then `<`, `>`, `"`, `'`. Private `attr(String)` is `escape` wrapped so null becomes the empty string.

- [ ] **Step 5: Run it**

Run: `mvn -B -o -Dtest=NodeXmlWriterTest test`
Expected: `Tests run: 9, Failures: 0`.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat(contract): render the node XML the controller parses"
```

---

### Task 3: Prove the XML against the controller's own parser

**Files:**
- Create: `src/test/java/com/nosm/elearning/ariadne/runtime/LslFlatParser.java`
- Create: `src/test/java/com/nosm/elearning/ariadne/runtime/LslContractTest.java`

**Interfaces:**
- Consumes: `NodeXmlWriter.toXml(NodeView, String, int)` from task 2.
- Produces: `LslFlatParser.Result` with `String nodeId`, `String sessionId`, `List<String> linkLabels`, `List<String> linkRefs`, `List<AriadneAsset> assets`. Test scope only.

- [ ] **Step 1: Write the mirror**

This is a transcription of `controller.lsl:352-405` (`parseAssets`) and `:410-495` (`parseFeed`), not an improvement on it. Do not "fix" it; a nicer parser here would hide the very bugs this test exists to catch. If you change it, re-read those line ranges first.

```java
package com.nosm.elearning.ariadne.runtime;

import java.util.ArrayList;
import java.util.List;

/**
 * Test-scope mirror of the in-world parser. Mirrors controller.lsl:352-495 exactly:
 * flat chunking on " />, />, <, >, newline, element = text before the first space,
 * attributes = name="value" pairs, assets read as <asset> blocks with child elements.
 */
final class LslFlatParser {

    record Result(String nodeId, String sessionId, List<String> linkLabels,
                  List<String> linkRefs, List<AriadneAsset> assets) {}

    static Result parse(String body) {
        List<String> labels = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        String nodeId = "";
        String sessionId = "";

        for (String line : body.split("\"/>|/>|<|>|\n", -1)) {
            int space = line.indexOf(' ');
            String element = space < 0 ? "" : line.substring(0, space);
            if (space < 0) {
                continue;
            }
            String[] parts = line.substring(space + 1).split("=\"|\" ", -1);
            for (int i = 0; i + 1 < parts.length; i += 2) {
                String name = parts[i];
                String value = parts[i + 1];
                if (element.equals("link")) {
                    if (name.equals("label")) labels.add(value);
                    if (name.equals("ref")) refs.add(value);
                } else if (element.equals("node")) {
                    if (name.equals("id")) nodeId = value;
                } else if (element.equals("session")) {
                    if (name.equals("id")) sessionId = value;
                }
            }
        }
        return new Result(nodeId, sessionId, labels, refs, parseAssets(body));
    }

    private static List<AriadneAsset> parseAssets(String body) {
        List<AriadneAsset> out = new ArrayList<>();
        int pos = body.indexOf("<asset>");
        while (pos != -1) {
            String rest = body.substring(pos + 7);
            int end = rest.indexOf("</asset>");
            if (end == -1) {
                break;
            }
            String block = rest.substring(0, end);
            out.add(new AriadneAsset(
                Integer.parseInt(child(block, "id")),
                child(block, "type"),
                child(block, "name"),
                child(block, "value"),
                child(block, "target")));
            pos = body.indexOf("<asset>", pos + 7 + end);
        }
        return out;
    }

    private static String child(String block, String tag) {
        int start = block.indexOf("<" + tag + ">") + tag.length() + 2;
        int end = block.indexOf("</" + tag + ">");
        return start < tag.length() + 2 || end < 0 ? "" : block.substring(start, end);
    }
}
```

- [ ] **Step 2: Write the contract test**

```java
package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LslContractTest {

    private final NodeXmlWriter writer = new NodeXmlWriter();

    private static NodeView chestPain(String content) {
        return new NodeView(12, "Chest pain", "Mr Bell", content, false,
            List.of(new OptionLink(57, 13, "Ask about radiation"),
                    new OptionLink(58, 14, "Start oxygen"),
                    new OptionLink(61, 15, "Order ECG")),
            List.of(new AriadneAsset(1, "SLAnimation", "clutch_chest",
                    "http://example.org/sl/chest.bvh", "a1b2c3d4")));
    }

    @Test
    void the_in_world_parser_recovers_three_labels_and_three_refs() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("Mr Bell is pale."), "9f2c41", 9));

        assertThat(result.linkLabels())
            .containsExactly("Ask about radiation", "Start oxygen", "Order ECG");
        assertThat(result.linkRefs()).containsExactly("13", "14", "15");
        assertThat(result.nodeId()).isEqualTo("12");
        assertThat(result.sessionId()).isEqualTo("9f2c41");
    }

    @Test
    void the_in_world_asset_block_parser_recovers_all_five_fields() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("Mr Bell is pale."), "9f2c41", 9));

        assertThat(result.assets()).containsExactly(
            new AriadneAsset(1, "SLAnimation", "clutch_chest",
                "http://example.org/sl/chest.bvh", "a1b2c3d4"));
    }

    @Test
    void markup_in_the_content_does_not_become_a_phantom_link() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("BP < 90 & link label=\"x\""), "9f2c41", 9));

        assertThat(result.linkLabels()).hasSize(3);
        assertThat(result.linkLabels()).doesNotContain("x");
        assertThat(result.linkRefs()).hasSize(3);
    }

    @Test
    void an_end_node_yields_no_links_for_the_parser() {
        NodeView end = new NodeView(28, "Outcome", "Outcome", "Done.", true, List.of(), List.of());
        LslFlatParser.Result result = LslFlatParser.parse(writer.toXml(end, "9f2c41", 9));

        assertThat(result.linkLabels()).isEmpty();
        assertThat(result.linkRefs()).isEmpty();
    }
}
```

- [ ] **Step 3: Run it**

Run: `mvn -B -o -Dtest=LslContractTest test`
Expected: green on the first two. If `markup_in_the_content_does_not_become_a_phantom_link` fails, do not weaken it: the writer must escape content so the chunk cannot start with a bare `link` followed by known attribute names. Report the failure with the emitted XML if escaping alone is not enough.

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "test(contract): parse the writer output with a mirror of the in-world parser"
```

---

### Task 4: Settings have defaults that match the controller

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/InstanceSettings.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsDefaults.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsRules.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/settings/SettingsDefaultsTest.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/settings/SettingsRulesTest.java`

**Interfaces:**
- Consumes: nothing.
- Produces: `record InstanceSettings(Map<String, String> values)` with `String value(String key)`, `boolean bool(String key)`, `int intValue(String key, int fallback)`; `static Map<String, String> SettingsDefaults.values()`; `static java.util.Optional<String> SettingsRules.errorFor(String key, String value)`.
- Rejects: a value the key cannot hold, with one complete sentence the page can show and the HTTP layer can return unchanged.

- [ ] **Step 1: Write the failing test**

```java
package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsDefaultsTest {

    @Test
    void the_v1_keys_carry_the_values_declared_in_the_controller() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());

        assertThat(s.bool("gShowNodeLabel")).isFalse();
        assertThat(s.bool("gShowHUD")).isTrue();
        assertThat(s.bool("gShowObjects")).isTrue();
        assertThat(s.bool("gShowSession")).isTrue();
        assertThat(s.bool("gQuickOption")).isFalse();
        assertThat(s.bool("gQuickStart")).isFalse();
        assertThat(s.intValue("gPIVOTEChannel", 0)).isEqualTo(687686);
        assertThat(s.intValue("gMediaCh", 0)).isEqualTo(-63342);
        assertThat(s.intValue("gMediaFace", -1)).isZero();
        assertThat(s.value("gMediaLink")).isEqualTo("LINK_THIS");
        assertThat(s.intValue("maxOptions", 0)).isEqualTo(9);
        assertThat(s.intValue("sessionTtlMinutes", 0)).isEqualTo(60);
    }

    @Test
    void booleans_are_stored_uppercase_and_parsed_case_insensitively() {
        assertThat(SettingsDefaults.values().get("gShowHUD")).isEqualTo("TRUE");
        assertThat(new InstanceSettings(java.util.Map.of("gShowHUD", "false")).bool("gShowHUD")).isFalse();
    }

    @Test
    void an_unknown_key_has_no_value() {
        assertThat(new InstanceSettings(java.util.Map.of()).value("gNotAKey")).isNull();
    }

    @Test
    void the_five_render_keys_carry_their_defaults() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());

        assertThat(s.value("textImageMode")).isEqualTo("off");
        assertThat(s.intValue("textImageWidth", 0)).isEqualTo(1024);
        assertThat(s.value("textImageScale")).isEqualTo("medium");
        assertThat(s.intValue("textImageSeconds", 0)).isEqualTo(6);
        assertThat(s.value("mediaBaseUrl")).isEmpty();
    }

    @Test
    void the_whitelist_is_seventeen_keys_in_a_stable_order() {
        assertThat(SettingsDefaults.values()).hasSize(17);
        assertThat(SettingsDefaults.values().keySet())
            .containsExactly("gShowNodeLabel", "gShowHUD", "gShowObjects", "gShowSession",
                             "gQuickOption", "gQuickStart", "gPIVOTEChannel", "gMediaCh",
                             "gMediaFace", "gMediaLink", "maxOptions", "sessionTtlMinutes",
                             "textImageMode", "textImageWidth", "textImageScale",
                             "textImageSeconds", "mediaBaseUrl");
    }

    @Test
    void the_budget_is_not_a_key_because_the_controller_compiles_it_in() {
        assertThat(SettingsDefaults.values()).doesNotContainKey("textBudget");
    }
}
```

`src/test/java/com/nosm/elearning/ariadne/settings/SettingsRulesTest.java`:

```java
package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsRulesTest {

    @Test
    void the_closed_sets_accept_only_their_members() {
        assertThat(SettingsRules.errorFor("textImageMode", "auto")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageMode", "sometimes"))
            .hasValue("textImageMode must be off, auto or always");

        assertThat(SettingsRules.errorFor("textImageWidth", "2048")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageWidth", "4096"))
            .hasValue("textImageWidth must be 512, 1024 or 2048");

        assertThat(SettingsRules.errorFor("textImageScale", "large")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageScale", "huge"))
            .hasValue("textImageScale must be small, medium or large");
    }

    @Test
    void the_dwell_time_is_an_integer_inside_its_range() {
        assertThat(SettingsRules.errorFor("textImageSeconds", "6")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "3")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "30")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "1"))
            .hasValue("textImageSeconds must be between 3 and 30");
        assertThat(SettingsRules.errorFor("textImageSeconds", "6.5"))
            .hasValue("textImageSeconds must be between 3 and 30");
    }

    @Test
    void the_media_base_url_must_be_a_host_a_player_can_reach() {
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "")).isEmpty();
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://100.64.12.7:8080/ariadne")).isEmpty();
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "https://ariadne.example.org")).isEmpty();

        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://127.0.0.1:8080/ariadne"))
            .hasValue("the player cannot reach 127.0.0.1");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://localhost:8080/ariadne"))
            .hasValue("the player cannot reach localhost");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://100.64.12.7:8080/ariadne/"))
            .hasValue("mediaBaseUrl must not end with a slash");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "/ariadne"))
            .hasValue("mediaBaseUrl must be an absolute http or https URL");
    }

    @Test
    void keys_the_rules_do_not_own_are_left_alone() {
        assertThat(SettingsRules.errorFor("maxOptions", "9")).isEmpty();
        assertThat(SettingsRules.errorFor("gShowHUD", "TRUE")).isEmpty();
    }
}
```

- [ ] **Step 2: Run and confirm it does not compile**

Run: `mvn -B -o -Dtest=SettingsDefaultsTest,SettingsRulesTest test`
Expected: `cannot find symbol: class InstanceSettings` and `cannot find symbol: class SettingsRules`.

- [ ] **Step 3: Implement the record and the defaults**

`SettingsDefaults.values()` returns a `LinkedHashMap` in this key order and with these values:

| key | value | source |
| --- | --- | --- |
| `gShowNodeLabel` | `FALSE` | `controller.lsl:72-80` |
| `gShowHUD` | `TRUE` | `controller.lsl:72-80` |
| `gShowObjects` | `TRUE` | `controller.lsl:72-80` |
| `gShowSession` | `TRUE` | `controller.lsl:72-80` |
| `gQuickOption` | `FALSE` | `controller.lsl:72-80` |
| `gQuickStart` | `FALSE` | `controller.lsl:72-80` |
| `gPIVOTEChannel` | `687686` | `controller.lsl:105-118` |
| `gMediaCh` | `-63342` | `controller.lsl:105-118` |
| `gMediaFace` | `0` | `controller.lsl:105-118` |
| `gMediaLink` | `LINK_THIS` | `controller.lsl:57-58` |
| `maxOptions` | `9` | spec O1, not a controller constant |
| `sessionTtlMinutes` | `60` | spec 09 |
| `textImageMode` | `off` | spec 13, keeps the 67 character contract until the renderer ships |
| `textImageWidth` | `1024` | experiment 2026-11-30, sharp enough at face size, 2048 buys nothing |
| `textImageScale` | `medium` | experiment, 40 pt on 1024 reads at 256 px simulated width |
| `textImageSeconds` | `6` | experiment, dwell per page |
| `mediaBaseUrl` | empty | no value means no player-reachable host has been set |

`InstanceSettings.bool` compares `equalsIgnoreCase("TRUE")`; `intValue` parses and returns `fallback` on a null, blank or unparseable value. `value` returns null for a key that is absent, and an empty string is a real value, not a missing one, which is why `mediaBaseUrl` can be empty and still be present.

`SettingsRules.errorFor` is a pure function with no Spring and no I/O: it returns `Optional.empty()` when it accepts the value, and one complete sentence when it refuses it. Those exact sentences are what the settings page shows and what the HTTP layer returns, so they are asserted as literals. `null` and blank are refused for the four non-URL keys with the same sentence as an out of range value, because a blank is not a valid mode, width, scale or dwell. `mediaBaseUrl` accepts blank. Otherwise it must parse as a URI with a scheme of `http` or `https` and a non-empty host, must not end with `/`, and its host must not be `127.0.0.1`, `localhost`, `::1` or `0.0.0.0`; the refusal names the host. Keys the rules do not own, including the twelve controller keys, pass through untouched because slice 1 has no rules for them yet.

- [ ] **Step 4: Run it and commit**

Run: `mvn -B -o -Dtest=SettingsDefaultsTest test` then

```bash
git add -A
git commit -m "feat(settings): defaults and validation rules for the render keys"
```

---


### Task 5: Serve settings over HTTP, with no secret in the document

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/JsonFileSettingsStore.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsXmlWriter.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsController.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/settings/SettingsConfiguration.java`
- Modify: `src/main/resources/application.yml` (add `ariadne.settings.file: ${ARIADNE_SETTINGS_FILE:data/settings.json}`)
- Test: `src/test/java/com/nosm/elearning/ariadne/settings/SettingsControllerTest.java`
- Test fixture: `src/test/resources/settings-test.json`

**Interfaces:**
- Consumes: `InstanceSettings`, `SettingsDefaults`, `SettingsRules`.
- Produces: `interface SettingsStore { InstanceSettings load(); void save(InstanceSettings settings); }`, `String SettingsXmlWriter.toXml(InstanceSettings)`, `GET /api/settings` as XML, `PUT /api/settings/{key}` taking a form parameter `value`, and the store itself as the only way anything reads settings.
- Status codes for the write: 200 with the single `<setting ... />` element applied, 404 for a key outside the whitelist, 405 for a key in the read-only set, 422 with an `<error code="422">` document whose text is the `SettingsRules` sentence.
- The write endpoint is unauthenticated in slice 1 because there are no roles yet. It must not be reachable from outside the authoring host; slice 3 gates it with the publisher role.

- [ ] **Step 1: Write the failing test**

```java
package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.catalog.file=src/test/resources/catalog-test.json",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
class SettingsControllerTest {

    @Autowired
    MockMvc mvc;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    @BeforeEach
    void seed_the_store_from_the_fixture() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    @Test
    void settings_are_xml_keyed_by_the_controller_names() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(status().isOk())
           .andExpect(content().contentType("application/xml;charset=UTF-8"))
           .andExpect(content().string(containsString("<setting name=\"gQuickOption\" value=\"TRUE\" />")))
           .andExpect(content().string(containsString("<setting name=\"maxOptions\" value=\"7\" />")));
    }

    @Test
    void a_stored_secret_is_never_serialised() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(status().isOk())
           .andExpect(content().string(not(containsString("gServicePwd"))))
           .andExpect(content().string(not(containsString("gServiceUID"))));
    }

    @Test
    void an_unknown_stored_key_is_ignored() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(content().string(not(containsString("gNotInTheWhitelist"))));
    }

    @Test
    void a_render_key_is_written_and_read_back() throws Exception {
        mvc.perform(put("/api/settings/textImageWidth").param("value", "2048"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"2048\" />")));

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"2048\" />")));
    }

    @Test
    void an_out_of_range_render_value_is_refused_and_changes_nothing() throws Exception {
        mvc.perform(put("/api/settings/textImageWidth").param("value", "4096"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(content().string(containsString("textImageWidth must be 512, 1024 or 2048")));

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"1024\" />")));
    }

    @Test
    void a_loopback_media_base_is_refused_and_a_reachable_one_is_taken() throws Exception {
        mvc.perform(put("/api/settings/mediaBaseUrl").param("value", "http://127.0.0.1:8080/ariadne"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(content().string(containsString("the player cannot reach 127.0.0.1")));

        mvc.perform(put("/api/settings/mediaBaseUrl").param("value", "http://100.64.12.7:8080/ariadne"))
           .andExpect(status().isOk());

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"mediaBaseUrl\" value=\"http://100.64.12.7:8080/ariadne\" />")));
    }

    @Test
    void the_compiled_budget_key_is_read_only() throws Exception {
        mvc.perform(put("/api/settings/textBudget").param("value", "80"))
           .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void a_key_outside_the_whitelist_is_not_found() throws Exception {
        mvc.perform(put("/api/settings/gNotInTheWhitelist").param("value", "x"))
           .andExpect(status().isNotFound());
    }
}
```

`src/test/resources/settings-test.json`:

```json
{
  "gQuickOption": "TRUE",
  "maxOptions": "7",
  "gServicePwd": "redacted-in-fixture-not-a-real-value",
  "gServiceUID": "someone",
  "gNotInTheWhitelist": "x"
}
```

The secret value here is a placeholder chosen for this test; it is not, and must never be, the value from `C.java`.

The write tests share one store file, so the suite points `ariadne.settings.file` at `target/test-settings.json` and copies the fixture over it in `@BeforeEach`. Writing straight at the fixture under `src/test/resources` would leave a dirty tree after a run and make the second run start from the first run's state. With the seeding, `textImageWidth` is `1024` at the start of every test, which is what the refusal test asserts.

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=SettingsControllerTest test`
Expected: 404 on `GET /api/settings` and on `PUT /api/settings/textImageWidth`, because neither mapping exists yet.

- [ ] **Step 3: Implement the store, the writer and the controller**

`JsonFileSettingsStore.load()` reads the file if it exists, layers its values over `SettingsDefaults.values()`, and never throws for a missing file, because an instance with no file is a valid instance with defaults. A malformed file throws `IllegalStateException("settings not readable: <path>")` so an operator sees it immediately rather than getting silent defaults.

`save` writes the whole document that `load` would return, so the file never holds a key the whitelist does not know, and it writes to a temporary file in the same directory then moves it into place with `ATOMIC_MOVE`, so a half written file is not observable. Nothing is cached: `load` re-reads, `save` does not retain a snapshot. This is deliberate. A cached `InstanceSettings` created at startup would mean an operator changes `maxOptions` on the page and the node route keeps serving the old cap until a restart, which is exactly the kind of split brain that makes people stop trusting the settings page.

`SettingsXmlWriter.toXml` emits `<settings>` with one `<setting name="..." value="..." />` per key, in whitelist order: only the seventeen keys of `SettingsDefaults`, so stored extras and secrets cannot escape. Values are XML escaped. `textBudget` is deliberately absent from the document, even though the page shows it, because the controller compiles that number in and a value in the document could only ever disagree with it.

`SettingsController` exposes two mappings:

- `@GetMapping("/api/settings")` returns the document.
- `@PutMapping("/api/settings/{key}")` with `@RequestParam String value` answers, in this order: 405 if `key` is in `READ_ONLY_KEYS` (`Set.of("textBudget")`, with a comment naming `controller.lsl:862`), 404 if `key` is not in `SettingsDefaults`, 422 with `<error code="422">sentence</error>` if `SettingsRules.errorFor` refuses the value, otherwise 200 with the applied `<setting ... />` element after `store.save` of the merged map. The 405 comes before the 404 so a compiled constant is never reported as a typo.

`SettingsConfiguration` declares `@Bean SettingsStore settingsStore(@Value("${ariadne.settings.file}") String path)`. There is no `InstanceSettings` bean: consumers inject `SettingsStore` and call `load()` per request, so one write changes every reader at once.

- [ ] **Step 4: Run it and the whole suite**

Run: `mvn -B -o test`
Expected: green, under 30 s.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(settings): serve and validate instance settings over HTTP"
```

---


### Task 6: Serve a node from a library, with real 404s

**Files:**
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeLibrary.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/MapCatalog.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/JsonNodeLibrary.java`
- Create: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeContractController.java`
- Create: `src/main/resources/demo/catalog.json`
- Modify: `src/main/resources/application.yml` (add `ariadne.catalog.file: ${ARIADNE_CATALOG_FILE:data/catalog.json}`)
- Test: `src/test/java/com/nosm/elearning/ariadne/runtime/NodeContractControllerTest.java`
- Test fixture: `src/test/resources/catalog-test.json`

**Interfaces:**
- Consumes: `NodeView`, `OptionLink`, `AriadneAsset`, `NodeXmlWriter` from task 2; `SettingsStore` from task 5.
- Produces: `interface NodeLibrary { Optional<NodeView> publishedNode(String mapSlug, int nodeId); Optional<String> currentMapSlug(); }` and `GET /api/map/{slug}/node/{nodeId}` returning `NodeView` XML with 200, or `<error code="404">node not found</error>` / `<error code="404">map not found</error>`.

- [ ] **Step 1: Write the failing controller test**

```java
package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.catalog.file=src/test/resources/catalog-test.json",
    "ariadne.settings.file=src/test/resources/settings-test.json"
})
@AutoConfigureMockMvc
class NodeContractControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void a_published_node_is_served_as_xml() throws Exception {
        mvc.perform(get("/api/map/chest-pain-101/node/12").param("sessionId", "9f2c41"))
           .andExpect(status().isOk())
           .andExpect(content().contentType("application/xml;charset=UTF-8"))
           .andExpect(content().string(org.hamcrest.Matchers.containsString("count=\"3\"")))
           .andExpect(content().string(org.hamcrest.Matchers.containsString("label=\"Start oxygen\"")));
    }

    @Test
    void an_unknown_node_is_a_404_error_document() throws Exception {
        mvc.perform(get("/api/map/chest-pain-101/node/999"))
           .andExpect(status().isNotFound())
           .andExpect(content().contentType("application/xml;charset=UTF-8"))
           .andExpect(content().string(org.hamcrest.Matchers.containsString("<error code=\"404\">node not found</error>")));
    }

    @Test
    void an_unknown_map_is_a_404_error_document() throws Exception {
        mvc.perform(get("/api/map/trauma-201/node/12"))
           .andExpect(status().isNotFound())
           .andExpect(content().string(org.hamcrest.Matchers.containsString("map not found")));
    }

    @Test
    void the_max_attribute_comes_from_settings_not_from_the_map() throws Exception {
        mvc.perform(get("/api/map/chest-pain-101/node/12"))
           .andExpect(status().isOk())
           .andExpect(content().string(org.hamcrest.Matchers.containsString("count=\"3\" max=\"7\"")));
    }
}
```

The last test pins `max` to the `settings-test.json` fixture value 7, which is deliberately different from the default 9 so a hard-coded 9 cannot pass.

- [ ] **Step 2: Run it and confirm the red**

Run: `mvn -B -o -Dtest=NodeContractControllerTest test`
Expected: 404 on `/api/map/...` because no mapping exists yet.

- [ ] **Step 3: Write the port and the catalog adapter**

`NodeLibrary` is the interface above. `MapCatalog` loads a JSON file with Jackson into `Map<String, NodeView>` plus a `current` slug, keyed by map slug and node id, exposing `Optional<NodeView> node(String slug, int id)`, `Optional<String> current()`, and throwing `IllegalStateException("catalog not readable: <path>")` when the file is missing or malformed. `JsonNodeLibrary` implements `NodeLibrary` over a `MapCatalog`, is a `@Component`, and reads `${ariadne.catalog.file}` with `data/catalog.json` as the fallback.

The catalog file shape:

```json
{
  "current": "chest-pain-101",
  "maps": {
    "chest-pain-101": {
      "nodes": {
        "12": {
          "label": "Chest pain",
          "title": "Mr Bell",
          "content": "Mr Bell is pale and sweating.",
          "terminal": false,
          "links": [
            {"id": 57, "ref": 13, "label": "Ask about radiation"},
            {"id": 58, "ref": 14, "label": "Start oxygen"},
            {"id": 61, "ref": 15, "label": "Order ECG"}
          ],
          "assets": [
            {"id": 1, "type": "SLAnimation", "name": "clutch_chest",
             "value": "http://example.org/sl/chest.bvh", "target": "a1b2c3d4"}
          ]
        }
      }
    }
  }
}
```

Write `src/test/resources/catalog-test.json` as the above, and `src/main/resources/demo/catalog.json` as the same content (it is the manual curl fixture; a copy is fine and keeps the test independent of `src/main`).

- [ ] **Step 4: Write the controller**

`@RestController` with `@GetMapping("/api/map/{slug}/node/{nodeId}")`, `@RequestParam(required = false, defaultValue = "anonymous") String sessionId`. It asks `NodeLibrary.publishedNode`, asks the injected `SettingsStore` for `maxOptions` on every request (`store.load().intValue("maxOptions", 9)`), and returns `NodeXmlWriter.toXml(view, sessionId, max)`. Reading per request is what makes a settings write visible without a restart. Missing map and missing node both return `ResponseEntity.status(404).contentType(MediaType.APPLICATION_XML).body(NodeXmlWriter.error(404, "..."))`. The map check happens first so `trauma-201` says `map not found` even though node 12 exists elsewhere.

- [ ] **Step 5: Run it**

Run: `mvn -B -o -Dtest=NodeContractControllerTest test`
Expected: `Tests run: 4, Failures: 0`.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat(contract): serve published nodes over the map scoped route"
```

---


### Task 7: The legacy node path resolves the current map

**Files:**
- Modify: `src/main/java/com/nosm/elearning/ariadne/runtime/NodeContractController.java`
- Test: `src/test/java/com/nosm/elearning/ariadne/runtime/NodeContractControllerTest.java`

**Interfaces:**
- Consumes: `NodeLibrary.currentMapSlug()`.
- Produces: `GET /api/node/{nodeId}` returning byte-identical XML to the map-scoped route, and `<error code="409">no current map</error>` when the catalog has none.

- [ ] **Step 1: Add the failing tests**

```java
    @Test
    void the_legacy_path_serves_the_same_body_as_the_map_scoped_path() throws Exception {
        String scoped = mvc.perform(get("/api/map/chest-pain-101/node/12").param("sessionId", "9f2c41"))
                           .andReturn().getResponse().getContentAsString();
        String legacy = mvc.perform(get("/api/node/12").param("sessionId", "9f2c41"))
                           .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(legacy).isEqualTo(scoped);
    }

    @Test
    void without_a_current_map_the_legacy_path_is_a_conflict() throws Exception {
        // see step 3: this case runs against a catalog whose "current" is null
    }
```

For the second case, add `src/test/resources/catalog-nocurrent.json` (same map, `"current": null`) and a second test class `NodeContractNoCurrentMapTest` with the same `@SpringBootTest` properties but that fixture, asserting `status().isConflict()` and body `no current map`.

- [ ] **Step 2: Run and confirm the red**

Run: `mvn -B -o -Dtest=NodeContractControllerTest+NodeContractNoCurrentMapTest test`
Expected: the legacy route 404s because only `/api/map/...` is mapped.

- [ ] **Step 3: Implement the legacy route**

Add `@GetMapping("/api/node/{nodeId}")` that resolves `currentMapSlug()`, returns the same body as the scoped route when present, and 409 `<error code="409">no current map</error>` when absent. Keep the existing `NodeController` mapping `/api/node/health`; Spring allows both because the paths differ, but verify the boot test from task 1 still passes.

- [ ] **Step 4: Run the whole suite**

Run: `mvn -B -o test`
Expected: green, and the suite finishes in under 30 s.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat(contract): resolve the legacy node route against the current map"
```

---


### Task 8: Manual curl check against the running app

**Files:** none. This is the verification that the pieces are wired in a real JVM, not just under MockMvc.

- [ ] **Step 1: Start the app with the demo fixtures**

```bash
cd /home/rjodouin/Documents/git/nosm-verse/VERSE/src/ariadne4j
ARIADNE_CATALOG_FILE=src/main/resources/demo/catalog.json \
ARIADNE_SETTINGS_FILE=$(mktemp -d)/settings.json \
mvn -B -o spring-boot:run
```

- [ ] **Step 2: In a second shell, fetch both endpoints**

```bash
curl -sS -D- "http://127.0.0.1:8080/ariadne/api/map/chest-pain-101/node/12?sessionId=9f2c41"
curl -sS -D- "http://127.0.0.1:8080/ariadne/api/settings"
curl -sS -o /dev/null -w '%{http_code}\n' "http://127.0.0.1:8080/ariadne/api/map/chest-pain-101/node/999"
curl -sS -X PUT -d 'value=2048' "http://127.0.0.1:8080/ariadne/api/settings/textImageWidth"
curl -sS -o /dev/null -w '%{http_code}\n' -X PUT -d 'value=4096' "http://127.0.0.1:8080/ariadne/api/settings/textImageWidth"
curl -sS -o /dev/null -w '%{http_code}\n' -X PUT -d 'value=80' "http://127.0.0.1:8080/ariadne/api/settings/textBudget"
curl -sS -o /dev/null -w '%{http_code}\n' -X PUT -d 'value=7' "http://127.0.0.1:8080/ariadne/api/settings/maxOptions"
curl -sS "http://127.0.0.1:8080/ariadne/api/map/chest-pain-101/node/12?sessionId=9f2c41" | grep -o 'max="[0-9]*"'
```

Expected: `Content-Type: application/xml;charset=UTF-8`; a `<node id="12" ...>` document with `count="3" max="9"` and three `<link ... />`; a `<settings>` document with seventeen `<setting ... />`; `404` for the missing node; `<setting name="textImageWidth" value="2048" />` for the accepted write; `422` and `405` for the two refused writes; and `max="7"` from the last node call, where the first node call said `max="9"`. That difference is the point of the last two curls: it proves the node route reads the store per request instead of a snapshot taken at startup.

- [ ] **Step 3: Paste the real output into the task summary**

Do not paraphrase. If the body differs from the expectation, that is the finding; fix the code, not the expectation.

- [ ] **Step 4: Stop the app and commit nothing**

There is no code change in this task. If there was one, commit it under the task that owns it.

---


## Roadmap for the remaining slices

Each phase below gets its own plan document when the previous one is green and reviewed. They are listed here so slice 1 does not paint the ports into a corner.

**Slice 2, authoring API and storage** (features 01, 02, 03, 04, 06, 07, 11): Mongo adapter implementing `NodeLibrary` over immutable published revisions; map and node CRUD; the `link-order-gap`, `too-many-options` and `text-too-long` validators; `LslUrlEscape` mirroring `llEscapeURL` with the 67-character budget; publish and the single current-map pointer; three roles; OLab import. The port shape from task 6 is what this slice implements behind, so the writer and routes do not change.

**Slice 3, editor SPA** (features 01, 02, 03, 05, 12, 13): static SPA served from the same Spring app; graph, outline and preview with the 67-character parity rule; the settings page writing the same whitelisted keys through `PUT /api/settings/{key}`, publisher-only, with the secrets masked, the five text-image keys as controls (mode, width, scale, dwell, media base URL) with the `SettingsRules` sentence as the inline error, and `textBudget` shown read only with `controller.lsl:862` as its source.

**Slice 4, in-world controller** (features 10 and the LSL half of 08/09): rewrite the flat parser to read `count`, `id` and `number` from `<links>`/`<link>`; replace the six fixed prims with a rez/despawn pool; carry one token per prim; implement quick option, stale tokens, `option-prims-incomplete` and `option-count-invalid`; verify in a real simulator against the running backend, with the in-world setup guide updated.

**Slice 5, long text as an image** (features 03, 05, 08, 13, and `docs/specs/ariadne-node-editor/experiments/2026-11-30-text-as-image.md`): a renderer behind `textImageMode` that mints paged GIFs from node text using the five keys from task 4 (mode, width, scale and dwell shape the picture; the media base URL shapes the link the controller sends), a short `/m/<node><rev><page>.gif` route so the URL fits the 67 character parameter, a render cache keyed by revision and render settings so a republish cannot serve a stale picture, and the controller change that makes the `VPDImage` branch at `controller.lsl:253` reachable. Measured defaults: 1024 wide, medium (40 pt bold), 6 s per page, three pages and about 182 KB for 870 characters, 1.5 s of render time.

## Self-review of this plan

- Spec coverage in slice 1: root `node` with id (task 2), `<links count max>` (2, 6), per-link `id`/`number`/`ref`/`label` (2), stable ids and ascending numbers (2, by construction), assets as child elements (2, 3), session echoed twice (2), escaping (2, 3), no `option`/`questions` elements (2, absent by construction), settings keys, defaults and validation rules (4), settings XML, validated writes and secret exclusion (5), 404 error documents (6), legacy path (7). Session state, conditions, publish and prims are explicitly out of slice 1 and named in the roadmap.
- Uncovered by design, to be pinned in later slices: persistence across restarts of the JSON catalog is not a requirement; roles do not gate settings yet, so slice 1's write endpoint is open and must stay on the authoring host until slice 3 puts it behind the publisher role. Slice 1 also writes the five render keys without rendering anything: `textImageMode` is `off`, so the 67 character refusal still holds and slice 5 brings the renderer.
- Settings keys and ranges are copied from `README.md` section 5 and the scenarios in `features/13-instance-settings.feature`: `textImageMode` off/auto/always, `textImageWidth` 512/1024/2048, `textImageScale` small/medium/large, `textImageSeconds` 3 to 30, `mediaBaseUrl` absolute and not loopback, `textBudget` read only. Task 4 asserts the sentences, task 5 asserts the status codes, so a drift in the spec shows up as a failing test rather than as a page that quietly disagrees with its own API.
- Type consistency: `OptionLink(id, targetRef, label)` is used by the writer, the tests and the catalog loader; `toXml(NodeView, String, int)` keeps the session and the cap out of the model, so settings cannot drift per map, and the node route reads `SettingsStore` per request, so a settings write is visible on the next node call instead of at the next restart.

**Plan complete and saved to `docs/superpowers/plans/2026-11-30-ariadne-runtime-contract.md`.**
