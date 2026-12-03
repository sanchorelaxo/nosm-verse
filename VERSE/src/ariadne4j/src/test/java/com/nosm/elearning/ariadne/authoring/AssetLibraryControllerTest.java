package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.oar.dir=target/test-oar",
    "ariadne.assets.dir=target/test-assets",
    "ariadne.settings.file=target/test-settings-assets.json"
})
@AutoConfigureMockMvc
class AssetLibraryControllerTest {

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void seed() throws IOException {
        Path root = Path.of("target/test-assets");
        deleteTree(root);
        Files.createDirectories(root.resolve("SLTexture/Stucco Pack"));
        Files.write(root.resolve("SLTexture/Stucco Pack/wall.png"), new byte[2048]);
        Files.createDirectories(root.resolve("SLObject"));
        Files.write(root.resolve("SLObject/gate.dae"), new byte[512]);
        // Preview paired with the mesh by name, the way the DLC corpus ships them.
        Files.createDirectories(root.resolve("SLObject/images"));
        Files.write(root.resolve("SLObject/images/gate.jpg"), new byte[1024]);
        // A stale settings file from another test would otherwise decide the root.
        Files.deleteIfExists(Path.of("target/test-settings-assets.json"));
    }

    @Test
    void the_type_endpoint_lists_the_corpus_types_in_order() throws Exception {
        mvc.perform(get("/api/authoring/asset-types"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()").value(5))
           .andExpect(jsonPath("$[*].name", contains(
                   "SLObject", "SLTexture", "VPDText", "Scene", "Bundle")))
           .andExpect(jsonPath("$[0].hasFolder").value(true))
           .andExpect(jsonPath("$[0].family").value("SL"))
           .andExpect(jsonPath("$[2].hasFolder").value(false))
           .andExpect(jsonPath("$[2].family").value("VPD"))
           .andExpect(jsonPath("$[4].family").value("bundle"));
    }

    @Test
    void a_collection_type_reports_directory_names() throws Exception {
        mvc.perform(get("/api/authoring/asset-library").param("type", "SLTexture"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.kind").value("collections"))
           .andExpect(jsonPath("$.entries[*].name", contains("Stucco Pack")))
           .andExpect(jsonPath("$.entries[0].size").value(2048))
           .andExpect(jsonPath("$.entries[0].files").value(1));
    }

    @Test
    void a_flat_type_reports_file_names() throws Exception {
        mvc.perform(get("/api/authoring/asset-library").param("type", "SLObject"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.kind").value("files"))
           .andExpect(jsonPath("$.entries[*].name", contains("gate.dae")));
    }

    @Test
    void an_unknown_type_is_rejected() throws Exception {
        mvc.perform(get("/api/authoring/asset-library").param("type", "../../etc"))
           .andExpect(status().isBadRequest());
    }

    @Test
    void the_listing_names_the_preview_image_for_each_entry() throws Exception {
        mvc.perform(get("/api/authoring/asset-library").param("type", "SLObject"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.entries[0].preview").value("gate.jpg"));
    }

    @Test
    void the_preview_endpoint_serves_the_image_bytes() throws Exception {
        byte[] body = mvc.perform(get("/api/authoring/asset-image")
                        .param("type", "SLObject").param("name", "gate.dae"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("image/jpeg")))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(body).hasSize(1024);
    }

    @Test
    void an_entry_without_a_preview_is_a_404() throws Exception {
        mvc.perform(get("/api/authoring/asset-image")
                .param("type", "SLTexture").param("name", "Stucco Pack"))
           .andExpect(status().isNotFound());
    }

    @Test
    void the_preview_endpoint_refuses_an_unknown_type_or_an_escaping_name() throws Exception {
        mvc.perform(get("/api/authoring/asset-image")
                .param("type", "../../etc").param("name", "passwd"))
           .andExpect(status().isBadRequest());
        mvc.perform(get("/api/authoring/asset-image")
                .param("type", "SLObject").param("name", "../../etc/passwd"))
           .andExpect(status().isNotFound());
    }

    static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
        }
    }
}
