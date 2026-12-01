package com.nosm.elearning.ariadne.authoring;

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
 * The static asset editor is served from {@code static-locations} and carries the
 * asset-type selector with Scene as the eighth option plus the scene-file picker
 * plumbing. A smoke test only: it checks the page is reachable and contains the
 * markers the conditional select depends on, not the browser behaviour.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json",
    "ariadne.oar.dir=target/test-oar"
})
@AutoConfigureMockMvc
class AssetEditorPageTest {

    @Autowired MockMvc mvc;

    @Test
    void serves_the_editor_with_scene_in_the_type_selector_and_picker_plumbing() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
           .andExpect(content().string(containsString("id=\"assetType\"")))
           .andExpect(content().string(containsString("id=\"sceneValue\"")))
           .andExpect(content().string(containsString("/api/authoring/scene-files")))
           .andExpect(content().string(containsString("option value=\"SLAnimation\"")))
           .andExpect(content().string(containsString("option value=\"SLSound\"")))
           .andExpect(content().string(containsString("option value=\"SLObject\"")))
           .andExpect(content().string(containsString("option value=\"SLNotecard\"")))
           .andExpect(content().string(containsString("option value=\"VPDText\"")))
           .andExpect(content().string(containsString("option value=\"VPDImage\"")))
           .andExpect(content().string(containsString("option value=\"VPDMedia\"")))
           .andExpect(content().string(containsString("option value=\"Scene\"")));
    }
}
