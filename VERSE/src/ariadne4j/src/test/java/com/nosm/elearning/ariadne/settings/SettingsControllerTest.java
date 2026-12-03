package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.catalog.file=src/test/resources/catalog-test.json",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
class SettingsControllerTest {

    @Autowired
    MockMvc mvc;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    @BeforeEach
    void seed_the_store_from_the_fixture() throws IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    @Test
    void settings_are_xml_keyed_by_the_controller_names() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(status().isOk())
           .andExpect(content().contentType("application/xml;charset=UTF-8"))
           .andExpect(content().string(containsString("<setting name=\"gQuickOption\" value=\"TRUE\" />")))
           .andExpect(content().string(containsString("<setting name=\"maxOptions\" value=\"7\" />")));
    }

    @Test
    void a_stored_secret_is_never_serialised() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(status().isOk())
           .andExpect(content().string(not(containsString("gServicePwd"))))
           .andExpect(content().string(not(containsString("gServiceUID"))));
    }

    @Test
    void an_unknown_stored_key_is_ignored() throws Exception {
        mvc.perform(get("/api/settings"))
           .andExpect(content().string(not(containsString("gNotInTheWhitelist"))));
    }

    @Test
    void a_render_key_is_written_and_read_back() throws Exception {
        mvc.perform(put("/api/settings/textImageWidth").param("value", "2048"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"2048\" />")));

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"2048\" />")));
    }

    @Test
    void an_out_of_range_render_value_is_refused_and_changes_nothing() throws Exception {
        mvc.perform(put("/api/settings/textImageWidth").param("value", "4096"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(content().string(containsString("textImageWidth must be 512, 1024 or 2048")));

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"textImageWidth\" value=\"1024\" />")));
    }

    @Test
    void a_loopback_media_base_is_refused_and_a_reachable_one_is_taken() throws Exception {
        mvc.perform(put("/api/settings/mediaBaseUrl").param("value", "http://127.0.0.1:8080/ariadne"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(content().string(containsString("the player cannot reach 127.0.0.1")));

        mvc.perform(put("/api/settings/mediaBaseUrl").param("value", "http://100.64.12.7:8080/ariadne"))
           .andExpect(status().isOk());

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"mediaBaseUrl\" value=\"http://100.64.12.7:8080/ariadne\" />")));
    }

    @Test
    void the_compiled_budget_key_is_read_only() throws Exception {
        mvc.perform(put("/api/settings/textBudget").param("value", "80"))
           .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void every_settings_response_starts_with_the_xml_declaration() throws Exception {
        mvc.perform(put("/api/settings/textImageWidth").param("value", "2048"))
           .andExpect(status().isOk())
           .andExpect(content().string(startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")));

        mvc.perform(put("/api/settings/textImageWidth").param("value", "4096"))
           .andExpect(status().isUnprocessableEntity())
           .andExpect(content().string(startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")));

        mvc.perform(put("/api/settings/textBudget").param("value", "80"))
           .andExpect(status().isMethodNotAllowed())
           .andExpect(content().string(startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")));
    }

    @Test
    void a_key_outside_the_whitelist_is_not_found() throws Exception {
        mvc.perform(put("/api/settings/gNotInTheWhitelist").param("value", "x"))
           .andExpect(status().isNotFound());
    }

    @Test
    void the_scene_cap_is_written_and_read_back() throws Exception {
        mvc.perform(put("/api/settings/oarMaxMb").param("value", "12"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("<setting name=\"oarMaxMb\" value=\"12\" />")));

        mvc.perform(get("/api/settings"))
           .andExpect(content().string(containsString("<setting name=\"oarMaxMb\" value=\"12\" />")));
    }

    @Test
    void the_assets_dir_is_editable_and_a_missing_folder_is_refused() {
        try {
            org.springframework.test.web.servlet.MvcResult put = mvc.perform(
                    org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/settings/assetsDir")
                            .param("value", "target/test-assets"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("assetsDir must be an absolute folder path")))
                .andReturn();

            assertThat(put.getResponse().getContentAsString()).isNotEmpty();

            java.nio.file.Files.createDirectories(Path.of("target/ariadne-assets-probe"));
            String probe = Path.of("target/ariadne-assets-probe").toAbsolutePath().toString();
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/settings/assetsDir")
                            .param("value", probe))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "<setting name=\"assetsDir\" value=\"" + probe + "\" />")));

            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/settings/assetsDir")
                            .param("value", "/tmp/ariadne-assets-missing"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("assetsDir folder not found")));

            mvc.perform(get("/api/settings"))
                .andExpect(content().string(containsString(
                        "<setting name=\"assetsDir\" value=\"" + probe + "\" />")));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
