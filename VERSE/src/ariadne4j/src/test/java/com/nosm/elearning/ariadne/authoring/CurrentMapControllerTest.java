package com.nosm.elearning.ariadne.authoring;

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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The current-map surface over HTTP: pin a published revision as the one the
 * in-world controller serves, refuse a draft, and move {@code current} off the
 * previous map when a second one is chosen. Setup seeds the store directly,
 * because only the current route is under test here; the settings file is
 * reseeded from the fixture so the shared context reads a known state.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as the other authoring controller tests need.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CurrentMapControllerTest {

    @Autowired MockMvc mvc;
    @Autowired MapStore store;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    @BeforeEach
    void seed_the_settings_file() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   StandardCopyOption.REPLACE_EXISTING);
    }

    @Test void setting_a_published_map_as_current_answers_200() throws Exception {
        givenPublishedMap("chest-pain-101");
        mvc.perform(post("/api/authoring/current").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slug\":\"chest-pain-101\"}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.slug", is("chest-pain-101")))
           .andExpect(jsonPath("$.current", is(true)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.current", is(true)));
    }

    @Test void setting_an_unpublished_map_is_unprocessable() throws Exception {
        givenDraftMap("trauma-201");
        mvc.perform(post("/api/authoring/current").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slug\":\"trauma-201\"}"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.error", containsString("not published")));
        mvc.perform(get("/api/authoring/maps/trauma-201"))
           .andExpect(jsonPath("$.current", is(false)));
    }

    @Test void setting_a_second_map_moves_current_off_the_first() throws Exception {
        givenPublishedMap("chest-pain-101");
        givenPublishedMap("trauma-201");
        setCurrent("chest-pain-101");
        setCurrent("trauma-201");
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.current", is(false)));
        mvc.perform(get("/api/authoring/maps/trauma-201"))
           .andExpect(jsonPath("$.current", is(true)));
    }

    private void setCurrent(String slug) throws Exception {
        mvc.perform(post("/api/authoring/current").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slug\":\"" + slug + "\"}"))
           .andExpect(status().isOk());
    }

    /** A map with a start node, published so it may become current. */
    private void givenPublishedMap(String slug) {
        store.createMap(slug, "Chest pain", "author");
        store.createNode(slug, "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.publish(slug);
    }

    /** A bare draft map: never published, so it may not become current. */
    private void givenDraftMap(String slug) {
        store.createMap(slug, "Trauma", "author");
        store.createNode(slug, "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
    }
}
