package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.oar.dir=target/no-such-dir",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
class SceneFilesControllerEmptyTest {

    @Autowired
    MockMvc mvc;

    @Test
    void a_missing_scene_folder_lists_no_files() throws Exception {
        mvc.perform(get("/api/authoring/scene-files"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
           .andExpect(jsonPath("$.maxMb", org.hamcrest.Matchers.is(80)))
           .andExpect(jsonPath("$.files", hasSize(0)));
    }
}
