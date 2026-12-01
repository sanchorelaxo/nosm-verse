package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The import surface over HTTP: an OLab4 JSON export and a legacy labyrinth v3
 * XML file are carried into a fresh draft with a report of what could not be
 * carried over. Import is a one-way door into a new draft: the route creates a
 * map, never edits a published one. Fixtures are read with
 * {@code getResourceAsStream} so the test does not depend on the working
 * directory.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as the other authoring tests need.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ImportControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mvc;

    @Test void importing_the_olab_export_answers_201_with_six_nodes_and_seven_links() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("olab4-export-test.json", fixture("olab4-export-test.json"), null)))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("chest-pain-101")))
           .andExpect(jsonPath("$.nodes", is(6)))
           .andExpect(jsonPath("$.links", is(7)));
    }

    @Test void the_created_map_is_a_draft_at_revision_one() throws Exception {
        importFixture("olab4-export-test.json");
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("DRAFT")))
           .andExpect(jsonPath("$.revision", is(1)))
           .andExpect(jsonPath("$.startNodeId", is(1)));
    }

    @Test void the_titles_and_text_of_node_1_match_the_fixture() throws Exception {
        importFixture("olab4-export-test.json");
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.title", is("Arrival")))
           .andExpect(jsonPath("$.text", is("Mr Bell, 58.")));
    }

    @Test void link_topology_survives_id_remapping() throws Exception {
        importFixture("olab4-export-test.json");
        // Source node 3's two links pointed at source ids 8 and 13, which remap
        // to the fourth and sixth nodes created (imported ids 5 and 6). The raw
        // source ids must not leak into the stored topology.
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/3/links"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$", hasSize(2)))
           .andExpect(jsonPath("$[0].label", is("Interpret ECG")))
           .andExpect(jsonPath("$[0].targetRef", is(5)))
           .andExpect(jsonPath("$[0].number", is(1)))
           .andExpect(jsonPath("$[1].label", is("Refer to CCU")))
           .andExpect(jsonPath("$[1].targetRef", is(6)))
           .andExpect(jsonPath("$[1].number", is(2)));
        // Source node 1's second link pointed at source id 5, which remaps to
        // imported id 4; it is the node's second display option.
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/links"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$", hasSize(2)))
           .andExpect(jsonPath("$[1].label", is("Assess airway")))
           .andExpect(jsonPath("$[1].targetRef", is(4)))
           .andExpect(jsonPath("$[1].number", is(2)));
    }

    @Test void unsupported_elements_are_reported_not_fatal() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("olab4-export-test.json", fixture("olab4-export-test.json"), null)))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.unsupported", hasSize(2)))
           .andExpect(jsonPath("$.unsupported[?(@ =~ /.*SJT chest pain.*/)]", hasSize(1)))
           .andExpect(jsonPath("$.unsupported[?(@ =~ /.*lightning.*/)]", hasSize(1)));
        // The import still completed: the map exists and is usable.
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(status().isOk());
    }

    @Test void a_dry_run_answers_200_and_creates_nothing() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("olab4-export-test.json", fixture("olab4-export-test.json"), true)))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.nodes", is(6)))
           .andExpect(jsonPath("$.links", is(7)));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_duplicate_slug_is_refused() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chest pain 101\"}"));
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("olab4-export-test.json", fixture("olab4-export-test.json"), null)))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", containsString("chest-pain-101")));
    }

    @Test void a_broken_file_creates_nothing_and_names_the_position() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("broken.json", fixture("broken.json"), null)))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("line")))
           .andExpect(jsonPath("$.error", containsString("column")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void the_legacy_xml_import_answers_201_with_eight_nodes_and_the_root_start() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("labyrinth-v3.xml", fixture("labyrinth-v3-test.xml"), null)))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("legacy-labyrinth-v3")))
           .andExpect(jsonPath("$.nodes", is(8)));
        // The labyrinth root node (the first node, typed start) is the start.
        mvc.perform(get("/api/authoring/maps/legacy-labyrinth-v3"))
           .andExpect(jsonPath("$.startNodeId", is(1)));
        mvc.perform(get("/api/authoring/maps/legacy-labyrinth-v3/nodes/1"))
           .andExpect(jsonPath("$.title", is("Root")))
           .andExpect(jsonPath("$.type", is("START")));
    }

    @Test void a_large_import_is_bounded() throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("big.json", syntheticExport(2001), null)))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", is("the map has more than 2000 nodes")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_link_with_an_unknown_target_is_reported_not_materialized_as_an_open_link() throws Exception {
        String json = "{\"name\":\"Dangling\",\"nodes\":["
                + "{\"id\":1,\"title\":\"Start\",\"text\":\"t\",\"type\":\"start\","
                + "\"links\":[{\"targetId\":99,\"label\":\"Nowhere\",\"order\":1}]},"
                + "{\"id\":2,\"title\":\"End\",\"text\":\"t\",\"type\":\"end\"}]}";
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("dangling.json", json, null)))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("dangling")))
           .andExpect(jsonPath("$.nodes", is(2)))
           .andExpect(jsonPath("$.links", is(0)))
           .andExpect(jsonPath("$.unsupported[?(@ =~ /.*Nowhere.*/)]", hasSize(1)));
        // The dangling link was reported, not silently turned into an open link.
        mvc.perform(get("/api/authoring/maps/dangling/nodes/1/links"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_targetless_link_imports_as_an_open_link() throws Exception {
        String json = "{\"name\":\"Open ended\",\"nodes\":["
                + "{\"id\":1,\"title\":\"Start\",\"text\":\"t\",\"type\":\"start\","
                + "\"links\":[{\"label\":\"Decide later\",\"order\":1}]},"
                + "{\"id\":2,\"title\":\"End\",\"text\":\"t\",\"type\":\"end\"}]}";
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("open-ended.json", json, null)))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.links", is(1)));
        mvc.perform(get("/api/authoring/maps/open-ended/nodes/1/links"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$", hasSize(1)))
           .andExpect(jsonPath("$[0].label", is("Decide later")))
           .andExpect(jsonPath("$[0].targetRef").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test void a_link_the_store_would_reject_creates_nothing() throws Exception {
        // An empty label is refused by the store's addLink; the import must
        // validate the whole graph first so no half-built map is left behind.
        String json = "{\"name\":\"Atomic\",\"nodes\":["
                + "{\"id\":1,\"title\":\"Start\",\"text\":\"t\",\"type\":\"start\","
                + "\"links\":[{\"targetId\":2,\"label\":\"\",\"order\":1}]},"
                + "{\"id\":2,\"title\":\"End\",\"text\":\"t\",\"type\":\"end\"}]}";
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("atomic.json", json, null)))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the link label is required")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_link_with_an_overlong_label_creates_nothing() throws Exception {
        // The store's addLink refuses a label longer than 60 characters; the
        // import must catch that before the first write, like the empty case.
        String longLabel = "x".repeat(61);
        String json = "{\"name\":\"Overlong\",\"nodes\":["
                + "{\"id\":1,\"title\":\"Start\",\"text\":\"t\",\"type\":\"start\","
                + "\"links\":[{\"targetId\":2,\"label\":\"" + longLabel + "\",\"order\":1}]},"
                + "{\"id\":2,\"title\":\"End\",\"text\":\"t\",\"type\":\"end\"}]}";
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("overlong.json", json, null)))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the label may not exceed 60 characters")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_link_from_an_end_node_creates_nothing() throws Exception {
        String json = "{\"name\":\"End source\",\"nodes\":["
                + "{\"id\":1,\"title\":\"Start\",\"text\":\"t\",\"type\":\"start\"},"
                + "{\"id\":2,\"title\":\"End\",\"text\":\"t\",\"type\":\"end\","
                + "\"links\":[{\"targetId\":1,\"label\":\"Back\",\"order\":1}]}]}";
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody("end-source.json", json, null)))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("an end node has no options")));
        mvc.perform(get("/api/authoring/maps")).andExpect(jsonPath("$", hasSize(0)));
    }

    private void importFixture(String fileName) throws Exception {
        mvc.perform(post("/api/authoring/import").contentType(MediaType.APPLICATION_JSON)
                .content(importBody(fileName, fixture(fileName), null)))
           .andExpect(status().isCreated());
    }

    /** Reads a test resource by absolute path so the working directory does not matter. */
    private String fixture(String name) throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/" + name)) {
            assertThat(in).as("fixture %s is on the classpath", name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Builds the import request body with Jackson so the content needs no hand escaping. */
    private String importBody(String fileName, String content, Boolean dryRun) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fileName", fileName);
        body.put("content", content);
        if (dryRun != null) {
            body.put("dryRun", dryRun);
        }
        return MAPPER.writeValueAsString(body);
    }

    /** A minimal OLab-shaped export with the requested number of nodes. */
    private String syntheticExport(int nodeCount) {
        StringBuilder sb = new StringBuilder("{\"name\":\"Big map\",\"nodes\":[");
        for (int i = 1; i <= nodeCount; i++) {
            if (i > 1) {
                sb.append(',');
            }
            sb.append("{\"id\":").append(i)
              .append(",\"title\":\"n").append(i)
              .append("\",\"text\":\"t\",\"type\":\"")
              .append(i == 1 ? "start" : "middle").append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }
}
