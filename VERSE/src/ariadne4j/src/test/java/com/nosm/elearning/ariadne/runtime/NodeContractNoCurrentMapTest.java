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
    "ariadne.catalog.file=src/test/resources/catalog-nocurrent.json",
    "ariadne.settings.file=src/test/resources/settings-test.json"
})
@AutoConfigureMockMvc
class NodeContractNoCurrentMapTest {

    /** Keeps the JSON-catalog {@link NodeLibrary} as the runtime bean for this contract test. */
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
    void without_a_current_map_the_legacy_path_is_a_conflict() throws Exception {
        mvc.perform(get("/api/node/12"))
           .andExpect(status().isConflict())
           .andExpect(content().string(org.hamcrest.Matchers.containsString("<error code=\"409\">no current map</error>")));
    }
}
