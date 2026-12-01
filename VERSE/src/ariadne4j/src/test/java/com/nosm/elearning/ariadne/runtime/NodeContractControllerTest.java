package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.catalog.file=src/test/resources/catalog-test.json",
    "ariadne.settings.file=src/test/resources/settings-test.json"
})
@AutoConfigureMockMvc
class NodeContractControllerTest {

    /**
     * The runtime read side is now the authoring store, but this test pins the
     * slice-1 JSON-catalog contract. Overriding the {@code NodeLibrary} bean with
     * the {@link JsonNodeLibrary} over the test catalog keeps that adapter
     * covered and the slice-1 assertions exact.
     */
    @TestConfiguration
    static class CatalogNodeLibrary {
        @Bean
        @Primary
        NodeLibrary catalogNodeLibrary(@Value("${ariadne.catalog.file}") String path) {
            return new JsonNodeLibrary(path);
        }
    }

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

    @Test
    void the_legacy_path_serves_the_same_body_as_the_map_scoped_path() throws Exception {
        String scoped = mvc.perform(get("/api/map/chest-pain-101/node/12").param("sessionId", "9f2c41"))
                           .andReturn().getResponse().getContentAsString();
        String legacy = mvc.perform(get("/api/node/12").param("sessionId", "9f2c41"))
                           .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(legacy).isEqualTo(scoped);
    }
}
