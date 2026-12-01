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

import java.nio.file.Files;
import java.nio.file.Path;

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
 * The ordered traversal link surface over HTTP: create with a stable id and a
 * render-time number, list in authoring order, reorder, hide and delete. Every
 * setup step goes through the real endpoints, so the tests exercise the routes
 * in the order an author would.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as {@link NodeAuthoringControllerTest} needs; the settings
 * file is written fresh before each method so the link cap reads a known
 * {@code maxOptions}.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LinkAuthoringControllerTest {

    @Autowired MockMvc mvc;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void seed_the_settings_file() throws Exception {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.writeString(Path.of(settingsFile), "{\"maxOptions\":\"9\"}");
    }

    @Test void the_first_link_is_number_one_and_the_second_is_number_two() throws Exception {
        givenTrauma201();
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":2,\"label\":\"Ask about radiation\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.id", is(1)))
           .andExpect(jsonPath("$.order", is(1)))
           .andExpect(jsonPath("$.number", is(1)))
           .andExpect(jsonPath("$.hidden", is(false)))
           .andExpect(jsonPath("$.targetRef", is(2)))
           .andExpect(jsonPath("$.label", is("Ask about radiation")));
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Straight to ECG\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.id", is(2)))
           .andExpect(jsonPath("$.number", is(2)));
    }

    @Test void numbers_follow_authoring_order_and_rerank_after_a_delete() throws Exception {
        givenTrauma201();
        int a = addLink(1, 2, "Ask about radiation");
        int b = addLink(1, 2, "Ask about onset");
        int c = addLink(1, 3, "Straight to ECG");
        mvc.perform(delete("/api/authoring/maps/trauma-201/links/" + b)).andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/trauma-201/nodes/1/links"))
           .andExpect(jsonPath("$[0].id", is(a))).andExpect(jsonPath("$[0].number", is(1)))
           .andExpect(jsonPath("$[1].id", is(c))).andExpect(jsonPath("$[1].number", is(2)));
        assertThat(addLink(1, 2, "Repeat")).isGreaterThan(Math.max(a, Math.max(b, c)));
    }

    @Test void reorder_keeps_ids_and_swaps_numbers() throws Exception {
        givenTrauma201();
        int a = addLink(1, 2, "Ask about radiation");
        int b = addLink(1, 3, "Straight to ECG");
        mvc.perform(patch("/api/authoring/maps/trauma-201/links/reorder").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromNodeId\":1,\"ids\":[" + b + "," + a + "]}"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/trauma-201/nodes/1/links"))
           .andExpect(jsonPath("$[0].id", is(b))).andExpect(jsonPath("$[0].number", is(1)))
           .andExpect(jsonPath("$[1].id", is(a))).andExpect(jsonPath("$[1].number", is(2)));
    }

    @Test void a_reorder_that_is_not_a_permutation_is_refused() throws Exception {
        givenTrauma201();
        int a = addLink(1, 2, "Ask about radiation");
        addLink(1, 3, "Straight to ECG");
        mvc.perform(patch("/api/authoring/maps/trauma-201/links/reorder").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromNodeId\":1,\"ids\":[" + a + "]}"))
           .andExpect(status().isUnprocessableEntity());
        mvc.perform(patch("/api/authoring/maps/trauma-201/links/reorder").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromNodeId\":1,\"ids\":[" + a + "," + a + "]}"))
           .andExpect(status().isUnprocessableEntity());
    }

    @Test void an_empty_label_is_refused() throws Exception {
        givenTrauma201();
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":2,\"label\":\"\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the link label is required")));
    }

    @Test void a_label_over_sixty_characters_is_refused() throws Exception {
        givenTrauma201();
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":2,\"label\":\"" + "a".repeat(61) + "\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("60 characters")));
    }

    @Test void a_link_cannot_point_at_its_own_node() throws Exception {
        givenTrauma201();
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":1,\"label\":\"Loop\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("a link cannot point at its own node")));
    }

    @Test void a_target_that_is_not_a_node_in_this_map_is_refused() throws Exception {
        givenTrauma201();
        givenMap("chest-pain-101");
        // chest-pain-101 owns node ids 1..4; trauma-201 owns 1..3, so id 4 exists
        // in the other map only.
        givenNode("chest-pain-101", "START", "Arrival");
        givenNode("chest-pain-101", "MIDDLE", "ECG");
        givenNode("chest-pain-101", "MIDDLE", "Bloods");
        givenNode("chest-pain-101", "MIDDLE", "Disposition");
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":4,\"label\":\"Other map\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("the target is not a node in this map")));
    }

    @Test void two_links_to_the_same_target_are_allowed() throws Exception {
        givenTrauma201();
        addLink(1, 2, "Ask about radiation");
        addLink(1, 2, "Ask about onset");
        mvc.perform(get("/api/authoring/maps/trauma-201/nodes/1/links"))
           .andExpect(jsonPath("$.length()", is(2)));
    }

    @Test void a_repeated_label_warns_but_still_succeeds() throws Exception {
        givenTrauma201();
        addLink(1, 2, "Ask about radiation");
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Ask about radiation\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.warnings[0]", is("duplicate-link-label")));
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
                .content("{\"hidden\":true}"))
           .andExpect(status().isOk());
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Tenth\"}"))
           .andExpect(status().isCreated());
    }

    @Test void the_cap_message_names_the_live_max_options_setting() throws Exception {
        mvc.perform(put("/api/settings/maxOptions").param("value", "3")).andExpect(status().isOk());
        givenTrauma201();
        for (int i = 0; i < 3; i++) addLink(1, 2, "Option " + i);
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":3,\"label\":\"Fourth\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("at most 3 options")));
    }

    @Test void an_end_node_refuses_an_outgoing_link() throws Exception {
        givenTrauma201();
        mvc.perform(post("/api/authoring/maps/trauma-201/nodes/3/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":1,\"label\":\"Back\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("an end node has no options")));
    }

    @Test void a_hidden_link_keeps_its_id_and_order_but_has_no_number() throws Exception {
        givenTrauma201();
        int a = addLink(1, 2, "Ask about radiation");
        int b = addLink(1, 3, "Straight to ECG");
        mvc.perform(patch("/api/authoring/maps/trauma-201/links/" + a + "/hidden").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":true}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.id", is(a)))
           .andExpect(jsonPath("$.hidden", is(true)))
           .andExpect(jsonPath("$.number", is(0)));
        mvc.perform(get("/api/authoring/maps/trauma-201/nodes/1/links"))
           .andExpect(jsonPath("$[0].id", is(a))).andExpect(jsonPath("$[0].number", is(0)))
           .andExpect(jsonPath("$[1].id", is(b))).andExpect(jsonPath("$[1].number", is(1)));
    }

    private int addLink(int fromNodeId, int toNodeId, String label) throws Exception {
        String json = mvc.perform(post("/api/authoring/maps/trauma-201/nodes/" + fromNodeId + "/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":" + toNodeId + ",\"label\":\"" + label + "\"}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asInt();
    }

    private void givenTrauma201() throws Exception {
        givenMap("trauma-201");
        givenNode("trauma-201", "START", "Arrival");
        givenNode("trauma-201", "MIDDLE", "Radiation");
        givenNode("trauma-201", "END", "ECG");
    }

    private void givenMap(String slug) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + slug + "\",\"summary\":\"Rural ED triage\"}"))
           .andExpect(status().isCreated());
    }

    private void givenNode(String slug, String type, String text) throws Exception {
        mvc.perform(post("/api/authoring/maps/" + slug + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Node\",\"text\":\"" + text + "\",\"type\":\"" + type + "\",\"x\":0,\"y\":0}"))
           .andExpect(status().isCreated());
    }
}
