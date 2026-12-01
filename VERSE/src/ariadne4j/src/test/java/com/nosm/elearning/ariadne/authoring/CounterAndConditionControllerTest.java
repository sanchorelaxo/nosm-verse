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
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The counter and condition surface over HTTP: name a counter, watch it list
 * with its visibility, attach a node effect and a link condition that both name
 * it, and refuse the three mistakes the rules name. Every setup step goes
 * through the real endpoints, so the tests exercise the routes in the order an
 * author would.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as the node, link and asset tests need; the settings file
 * is reseeded from the fixture so the shared Spring context reads a known state.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CounterAndConditionControllerTest {

    @Autowired MockMvc mvc;

    @Autowired MapStore store;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void seed_the_settings_file() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   StandardCopyOption.REPLACE_EXISTING);
    }

    @Test void a_counter_is_created_and_listed_with_its_visible_flag() throws Exception {
        givenMapWithNode("chest-pain-101");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/counters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"aspirin_given\",\"startValue\":0,\"visible\":true,\"outOf\":1}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.name", is("aspirin_given")))
           .andExpect(jsonPath("$.startValue", is(0)))
           .andExpect(jsonPath("$.visible", is(true)))
           .andExpect(jsonPath("$.outOf", is(1)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/counters"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()", is(1)))
           .andExpect(jsonPath("$[0].name", is("aspirin_given")))
           .andExpect(jsonPath("$[0].visible", is(true)))
           .andExpect(jsonPath("$[0].startValue", is(0)))
           .andExpect(jsonPath("$[0].outOf", is(1)));
    }

    @Test void a_repeated_counter_name_is_a_conflict() throws Exception {
        givenMapWithNode("chest-pain-101");
        addCounter("chest-pain-101", "aspirin_given");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/counters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"aspirin_given\",\"startValue\":0,\"visible\":true,\"outOf\":1}"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error", is("counter aspirin_given already exists")));
    }

    @Test void a_node_effect_on_a_known_counter_answers_ok() throws Exception {
        givenMapWithNode("chest-pain-101");
        addCounter("chest-pain-101", "aspirin_given");
        mvc.perform(put("/api/authoring/maps/chest-pain-101/nodes/1/effects/aspirin_given")
                .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":1}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.nodeId", is(1)))
           .andExpect(jsonPath("$.counter", is("aspirin_given")))
           .andExpect(jsonPath("$.delta", is(1)));
    }

    @Test void a_link_condition_on_a_known_counter_answers_ok() throws Exception {
        givenTrauma201();
        addCounter("trauma-201", "aspirin_given");
        int link = addLink("trauma-201");
        mvc.perform(put("/api/authoring/maps/trauma-201/links/" + link + "/condition")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"aspirin_given\",\"op\":\"gte\",\"value\":1}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.condition.counter", is("aspirin_given")))
           .andExpect(jsonPath("$.condition.op", is("GTE")))
           .andExpect(jsonPath("$.condition.value", is(1)));
    }

    @Test void an_effect_that_names_an_unknown_counter_is_unprocessable() throws Exception {
        givenMapWithNode("chest-pain-101");
        mvc.perform(put("/api/authoring/maps/chest-pain-101/nodes/1/effects/missing")
                .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", is("unknown counter missing")));
    }

    @Test void a_condition_that_names_an_unknown_counter_is_unprocessable() throws Exception {
        givenTrauma201();
        int link = addLink("trauma-201");
        mvc.perform(put("/api/authoring/maps/trauma-201/links/" + link + "/condition")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"missing\",\"op\":\"eq\",\"value\":1}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", is("unknown counter missing")));
    }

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

    @Test void the_condition_operator_is_parsed_case_insensitively() throws Exception {
        givenTrauma201();
        addCounter("trauma-201", "aspirin_given");
        int link = addLink("trauma-201");
        mvc.perform(put("/api/authoring/maps/trauma-201/links/" + link + "/condition")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"aspirin_given\",\"op\":\"LT\",\"value\":2}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.condition.op", is("LT")));
    }

    @Test void a_duplicated_map_copies_its_counters_effects_and_conditions() throws Exception {
        givenTrauma201();
        addCounter("trauma-201", "aspirin_given");
        mvc.perform(put("/api/authoring/maps/trauma-201/nodes/1/effects/aspirin_given")
                .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":1}"))
           .andExpect(status().isOk());
        int link = addLink("trauma-201");
        mvc.perform(put("/api/authoring/maps/trauma-201/links/" + link + "/condition")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"aspirin_given\",\"op\":\"gte\",\"value\":1}"))
           .andExpect(status().isOk());

        mvc.perform(post("/api/authoring/maps/trauma-201/duplicate")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"trauma-201-copy\"}"))
           .andExpect(status().isCreated());

        // The copy lists the same counter by name ...
        mvc.perform(get("/api/authoring/maps/trauma-201-copy/counters"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()", is(1)))
           .andExpect(jsonPath("$[0].name", is("aspirin_given")));
        // ... its copied effect names that counter on the fresh node id ...
        List<NodeCounterEffect> copiedEffects = store.effects("trauma-201-copy", 1);
        assertThat(copiedEffects).extracting(NodeCounterEffect::counter).containsExactly("aspirin_given");
        // ... and a condition on the copy resolves against it (no unknown-counter 422).
        mvc.perform(put("/api/authoring/maps/trauma-201-copy/links/1/condition")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"counter\":\"aspirin_given\",\"op\":\"gte\",\"value\":1}"))
           .andExpect(status().isOk());
        // The source is unchanged.
        mvc.perform(get("/api/authoring/maps/trauma-201/counters"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()", is(1)));
        assertThat(store.effects("trauma-201", 1)).extracting(NodeCounterEffect::counter)
                .containsExactly("aspirin_given");
    }

    private void addCounter(String slug, String name) throws Exception {
        mvc.perform(post("/api/authoring/maps/" + slug + "/counters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"startValue\":0,\"visible\":true,\"outOf\":1}"))
           .andExpect(status().isCreated());
    }

    private int addLink(String slug) throws Exception {
        String json = mvc.perform(post("/api/authoring/maps/" + slug + "/nodes/1/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"toNodeId\":2,\"label\":\"Give aspirin\"}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asInt();
    }

    private void givenMapWithNode(String slug) throws Exception {
        givenMap(slug);
        givenNode(slug, "START");
    }

    private void givenTrauma201() throws Exception {
        givenMap("trauma-201");
        givenNode("trauma-201", "START");
        givenNode("trauma-201", "MIDDLE");
    }

    private void givenMap(String slug) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + slug + "\",\"summary\":\"Rural ED triage\"}"))
           .andExpect(status().isCreated());
    }

    private ResultActions givenNode(String slug, String type) throws Exception {
        return mvc.perform(post("/api/authoring/maps/" + slug + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Node\",\"text\":\"Mr Bell, 58.\",\"type\":\"" + type + "\",\"x\":0,\"y\":0}"))
            .andExpect(status().isCreated());
    }
}
