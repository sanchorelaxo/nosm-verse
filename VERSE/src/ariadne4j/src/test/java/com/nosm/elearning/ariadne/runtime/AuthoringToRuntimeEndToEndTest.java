package com.nosm.elearning.ariadne.runtime;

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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole slice-2 path in one request flow: author a map over the HTTP API,
 * validate it, publish it, then read a node back through the runtime route. The
 * test deliberately keeps the real {@code NodeLibrary} bean wiring (there is no
 * {@code @Primary} override here), so the XML the route serves can only have
 * come through {@link com.nosm.elearning.ariadne.authoring.AriadneNodeLibrary}
 * reading the real store. The authored slug is not in the catalog fixture, so a
 * 200 from the runtime route is itself proof that the store-backed library, and
 * not the slice-1 JSON catalog, answered.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AuthoringToRuntimeEndToEndTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mvc;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    @BeforeEach
    void seed_settings_from_the_fixture() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   StandardCopyOption.REPLACE_EXISTING);
    }

    @Test void an_authored_published_map_is_served_as_xml_through_the_real_library() throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Runtime Check"))))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", containsString("runtime-check")));

        mvc.perform(post("/api/authoring/maps/runtime-check/nodes").contentType(MediaType.APPLICATION_JSON)
                .content(node("Hello", "You arrive.", "START")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/runtime-check/nodes").contentType(MediaType.APPLICATION_JSON)
                .content(node("More", "Ask about radiation.", "MIDDLE")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/runtime-check/nodes").contentType(MediaType.APPLICATION_JSON)
                .content(node("Bye", "The end.", "END")))
           .andExpect(status().isCreated());

        mvc.perform(post("/api/authoring/maps/runtime-check/nodes/1/links").contentType(MediaType.APPLICATION_JSON)
                .content(link(2, "Go on")))
           .andExpect(status().isCreated());
        mvc.perform(post("/api/authoring/maps/runtime-check/nodes/2/links").contentType(MediaType.APPLICATION_JSON)
                .content(link(3, "Finish")))
           .andExpect(status().isCreated());

        mvc.perform(post("/api/authoring/maps/runtime-check/validate"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.valid", org.hamcrest.Matchers.is(true)));

        mvc.perform(post("/api/authoring/maps/runtime-check/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", org.hamcrest.Matchers.is("PUBLISHED")));

        mvc.perform(get("/api/map/runtime-check/node/1"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
           .andExpect(content().string(containsString("<node id=\"1\"")))
           .andExpect(content().string(containsString("label=\"Hello\"")))
           .andExpect(content().string(containsString("<link number=\"1\" id=\"1\" ref=\"2\" label=\"Go on\"")));
    }

    private static String node(String title, String text, String type) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("text", text);
        body.put("type", type);
        body.put("x", 0);
        body.put("y", 0);
        return json(body);
    }

    private static String link(int toNodeId, String label) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("toNodeId", toNodeId);
        body.put("label", label);
        return json(body);
    }

    private static String json(Map<String, Object> body) {
        try {
            return MAPPER.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
