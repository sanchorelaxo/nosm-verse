package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The node authoring surface over HTTP: create, read, edit with the 67 character
 * text budget and optimistic concurrency, move, visit-once and delete. Every
 * setup step goes through the real endpoints so the tests exercise the routes in
 * order; the one reference a node can carry (an outgoing link) is seeded through
 * the store, which the link routes of task 5 would otherwise create.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as {@link MapAuthoringControllerTest} needs; the settings
 * file is reseeded from the fixture before each method.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class NodeAuthoringControllerTest {

    @Autowired MockMvc mvc;
    @Autowired MapStore store;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    @BeforeEach
    void seed_the_store_from_the_fixture() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   StandardCopyOption.REPLACE_EXISTING);
    }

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

    @Test void node_ids_are_per_map_not_global() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "First");
        givenMap("trauma-201");
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Arrival\",\"text\":\"Trauma call.\",\"type\":\"START\",\"x\":0,\"y\":0}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.id", is(1)));
    }

    @Test void editing_the_text_updates_the_timestamp() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        String before = mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1")).andReturn()
                .getResponse().getContentAsString();
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Mr Bell, 58, clutching his chest.\",\"revision\":1}"))
           .andExpect(status().isOk());
        String after = mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1")).andReturn()
                .getResponse().getContentAsString();
        ObjectMapper mapper = new ObjectMapper();
        assertThat(mapper.readTree(after).get("updatedAt").asText())
            .isNotEqualTo(mapper.readTree(before).get("updatedAt").asText());
    }

    @Test void text_over_the_escaped_budget_is_refused_and_stores_nothing() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        String tooLong = "x".repeat(68);
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + tooLong + "\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("67 character media page budget")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is("Mr Bell, 58.")));
    }

    @Test void text_short_in_raw_length_but_long_escaped_is_refused() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        // 34 spaces: raw length 34 (under 67) but each space escapes to %20, so
        // the escaped length is 102. The budget must be the escaped length.
        String spaces = " ".repeat(34);
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + spaces + "\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("67 character media page budget")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is("Mr Bell, 58.")));
    }

    @Test void long_text_is_accepted_when_the_image_mode_is_on() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        mvc.perform(put("/api/settings/textImageMode").param("value", "auto"))
           .andExpect(status().isOk());
        String longText = "y".repeat(240);
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + longText + "\",\"revision\":1}"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is(longText)));
    }

    @Test void text_over_the_hard_limit_is_refused_in_any_mode() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        String tooLong = "z".repeat(4001);
        mvc.perform(put("/api/settings/textImageMode").param("value", "always"))
           .andExpect(status().isOk());
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + tooLong + "\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the text is too long")));
        // the image mode does not lift the hard limit, only the 67 character one
        mvc.perform(put("/api/settings/textImageMode").param("value", "off"))
           .andExpect(status().isOk());
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + tooLong + "\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the text is too long")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is("Mr Bell, 58.")));
    }

    @Test void the_67_character_budget_measures_text_with_markup_removed() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        // 65 letters inside markup: 82 escaped characters as stored, but the
        // media page carries the 65 letters, so the budget measures those.
        String marked = "<b>" + "a".repeat(65) + "</b>";
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + marked + "\",\"revision\":1}"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is(marked)));
    }

    @Test void unsafe_markup_is_stripped_before_it_is_stored() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Hello <script>alert(1)</script> <b onclick=\\\"x\\\">world</b>\",\"revision\":1}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.text", is("Hello  <b>world</b>")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.text", is("Hello  <b>world</b>")));
    }

    @Test void the_start_node_cannot_be_changed_to_an_end_node() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"END\",\"revision\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("start node cannot be an end node")));
    }

    @Test void a_middle_node_can_be_changed_to_an_end_node() throws Exception {
        givenMap("chest-pain-101");
        givenMiddle("chest-pain-101", "ECG");
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"END\",\"revision\":1}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.type", is("END")));
    }

    @Test void moving_a_node_changes_its_position_and_not_its_revision() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1/position").contentType(MediaType.APPLICATION_JSON)
                .content("{\"x\":260,\"y\":180}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.x", is(260)))
           .andExpect(jsonPath("$.y", is(180)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(jsonPath("$.revision", is(1)));
    }

    @Test void deleting_a_referenced_node_without_confirmation_is_a_conflict_naming_the_source() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        givenMiddle("chest-pain-101", "ECG");
        store.addLink("chest-pain-101", 1, 2, "ECG");
        mvc.perform(delete("/api/authoring/maps/chest-pain-101/nodes/2"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", containsString("node 1")));
    }

    @Test void deleting_a_node_with_confirmation_removes_it() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        givenMiddle("chest-pain-101", "ECG");
        mvc.perform(delete("/api/authoring/maps/chest-pain-101/nodes/2").param("confirm", "true"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/2"))
           .andExpect(status().isNotFound());
    }

    @Test void deleting_the_start_node_while_other_nodes_exist_is_refused() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        givenMiddle("chest-pain-101", "ECG");
        mvc.perform(delete("/api/authoring/maps/chest-pain-101/nodes/1"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("a new start node must be chosen first")));
    }

    @Test void a_stale_revision_is_a_conflict() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        // another author saves first
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"first save\",\"revision\":1}"));
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"second save\",\"revision\":1}"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", containsString("changed since it was loaded")));
    }

    @Test void the_nodes_of_a_map_are_listed_in_id_order() throws Exception {
        givenMap("chest-pain-101");
        givenStart("chest-pain-101", "Mr Bell, 58.");
        givenMiddle("chest-pain-101", "ECG");
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()", is(2)))
           .andExpect(jsonPath("$[0].id", is(1)))
           .andExpect(jsonPath("$[1].id", is(2)));
    }

    @Test void listing_nodes_of_a_missing_map_is_a_not_found() throws Exception {
        mvc.perform(get("/api/authoring/maps/no-such-map/nodes"))
           .andExpect(status().isNotFound());
    }

    private void givenMap(String slug) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + slug + "\",\"summary\":\"Rural ED triage\"}"))
           .andExpect(status().isCreated());
    }

    private void givenStart(String slug, String text) throws Exception {
        mvc.perform(post("/api/authoring/maps/" + slug + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Node\",\"text\":\"" + text + "\",\"type\":\"START\",\"x\":0,\"y\":0}"))
           .andExpect(status().isCreated());
    }

    private void givenMiddle(String slug, String text) throws Exception {
        mvc.perform(post("/api/authoring/maps/" + slug + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Node\",\"text\":\"" + text + "\",\"type\":\"MIDDLE\",\"x\":0,\"y\":0}"))
           .andExpect(status().isCreated());
    }
}
