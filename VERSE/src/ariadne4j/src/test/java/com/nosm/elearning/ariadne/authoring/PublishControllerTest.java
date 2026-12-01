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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The publish surface over HTTP: publish, rollback and unpublish, plus the
 * revision read the diff view of slice 3 needs. Every setup step seeds the
 * store directly, because only the publish routes are under test here; the
 * graph shape (a valid six node chain, or an empty map) is the smallest that
 * makes the validator speak.
 *
 * <p>{@code @DirtiesContext} gives each method a fresh {@code InMemoryMapStore}
 * singleton, exactly as {@link NodeAuthoringControllerTest} needs; the settings
 * file is reseeded from the fixture before each method.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class PublishControllerTest {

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

    @Test void a_valid_map_publishes_as_revision_two() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("PUBLISHED")))
           .andExpect(jsonPath("$.revision", is(2)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/revisions/2/nodes"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$", hasSize(6)));
    }

    @Test void publishing_does_not_set_the_map_current() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.current", is(false)));
    }

    @Test void a_published_revision_is_immutable_while_the_draft_moves_on() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("PUBLISHED")))
           .andExpect(jsonPath("$.revision", is(2)));
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"edited after publish\",\"revision\":1}"));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/revisions/2/nodes"))
           .andExpect(jsonPath("$[*].text", not(hasItem("edited after publish"))));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(jsonPath("$.revision", is(3)));
    }

    @Test void an_invalid_map_is_not_published() throws Exception {
        givenMap("chest-pain-101");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(jsonPath("$.errors[*].code", hasItem("no-start-node")));
        mvc.perform(get("/api/authoring/maps/chest-pain-101"))
           .andExpect(jsonPath("$.status", is("DRAFT")));
    }

    @Test void rollback_pins_the_map_to_a_published_revision() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"));   // revision 2
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"));   // revision 3
        mvc.perform(post("/api/authoring/maps/chest-pain-101/rollback").contentType(MediaType.APPLICATION_JSON)
                .content("{\"revision\":2}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("PUBLISHED")))
           .andExpect(jsonPath("$.revision", is(2)));
    }

    @Test void rollback_to_an_unpublished_revision_is_a_404() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/rollback").contentType(MediaType.APPLICATION_JSON)
                .content("{\"revision\":5}"))
           .andExpect(status().isNotFound());
    }

    @Test void unpublish_returns_the_map_to_draft() throws Exception {
        givenValidMap("chest-pain-101", 6);
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"));
        mvc.perform(post("/api/authoring/maps/chest-pain-101/unpublish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("DRAFT")));
    }

    @Test void a_map_with_a_targetless_open_link_publishes() throws Exception {
        givenMap("chest-pain-101");
        store.createNode("chest-pain-101", "Node 1", "short text", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "Node 2", "short text", NodeType.END, 0, 0);
        store.addLink("chest-pain-101", 1, null, "Decide later");
        store.addLink("chest-pain-101", 1, 2, "Go on");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/publish"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.status", is("PUBLISHED")));
    }

    /** A valid chain: node 1 is the start, node {@code nodeCount} is the end. */
    private void givenValidMap(String slug, int nodeCount) {
        store.createMap(slug, "", "author");
        store.createNode(slug, "Node 1", "short text", NodeType.START, 0, 0);
        for (int i = 2; i <= nodeCount; i++) {
            NodeType type = i == nodeCount ? NodeType.END : NodeType.MIDDLE;
            store.createNode(slug, "Node " + i, "short text", type, 0, 0);
        }
        for (int i = 1; i < nodeCount; i++) {
            store.addLink(slug, i, i + 1, "Option " + i);
        }
    }

    /** A bare draft: no nodes, so no start node, so the validator refuses it. */
    private void givenMap(String slug) {
        store.createMap(slug, "", "author");
    }
}
