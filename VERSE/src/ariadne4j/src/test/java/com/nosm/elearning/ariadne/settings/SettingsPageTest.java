package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The static settings page lists the effective instance settings and drives the
 * per-key PUT. A smoke test only: the page is reachable and carries the list and
 * the save markers the editing script depends on, not the browser behaviour.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
class SettingsPageTest {

    @Autowired MockMvc mvc;

    @Test
    void serves_the_settings_page_with_the_list_and_save_plumbing() throws Exception {
        mvc.perform(get("/settings.html"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
           .andExpect(content().string(containsString("id=\"settingsList\"")))
           .andExpect(content().string(containsString("/api/settings")));
    }

    @Test
    void the_asset_library_folder_is_labelled_for_the_operator() throws Exception {
        mvc.perform(get("/settings.html"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("assetsDir: 'Asset library folder'")))
           .andExpect(content().string(containsString("per asset type")));
    }
}
