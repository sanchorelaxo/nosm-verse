package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"ariadne.store=inmemory"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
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
