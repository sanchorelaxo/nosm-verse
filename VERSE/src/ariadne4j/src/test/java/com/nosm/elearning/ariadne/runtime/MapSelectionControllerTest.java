package com.nosm.elearning.ariadne.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The regbooth's map picker reads the list of maps a learner may choose. This
 * test pins that list over the real store-backed {@code NodeLibrary}: published
 * maps come back with their display names in a stable order, and a map still in
 * DRAFT is not offered. Each method dirties the context so the authored maps of
 * one method never leak into the next.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class MapSelectionControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mvc;

    @Test void published_maps_are_listed_with_names_in_name_order() throws Exception {
        publish("Zulu");
        publish("Alpha");
        draft("Hidden");

        mvc.perform(get("/api/maps"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()").value(2))
           .andExpect(jsonPath("$[0].slug").value("alpha"))
           .andExpect(jsonPath("$[0].name").value("Alpha"))
           .andExpect(jsonPath("$[1].slug").value("zulu"))
           .andExpect(jsonPath("$[1].name").value("Zulu"));
    }

    @Test void a_draft_map_is_not_offered() throws Exception {
        draft("Alpha");
        draft("Zulu");

        mvc.perform(get("/api/maps"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()").value(0));
    }

    private void publish(String name) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content(map(name)))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/" + slug(name) + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content(node("Root", "You arrive.", "START")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/" + slug(name) + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content(node("Leaf", "The end.", "END")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/" + slug(name) + "/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content(link(2, "Go on")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/" + slug(name) + "/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    private void draft(String name) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content(map(name)))
           .andExpect(status().isCreated());
    }

    private static String slug(String name) {
        return name.toLowerCase();
    }

    private static String map(String name) throws Exception {
        return MAPPER.writeValueAsString(Map.of("name", name, "summary", ""));
    }

    private static String node(String title, String text, String type) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("text", text);
        body.put("type", type);
        body.put("x", 0);
        body.put("y", 0);
        return MAPPER.writeValueAsString(body);
    }

    private static String link(int toNodeId, String label) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("toNodeId", toNodeId);
        body.put("label", label);
        return MAPPER.writeValueAsString(body);
    }
}
