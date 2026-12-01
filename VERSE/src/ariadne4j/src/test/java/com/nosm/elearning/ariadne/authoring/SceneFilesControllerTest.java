package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.oar.dir=target/test-oar",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
class SceneFilesControllerTest {

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void seed_scene_folder_and_settings() throws IOException {
        Path settings = Path.of("target/test-settings.json");
        Files.createDirectories(settings.getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), settings,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        Path oar = Path.of("target/test-oar");
        deleteTree(oar);
        Files.createDirectories(oar.resolve("images"));
        sparse(oar.resolve("lobby.tgz"), 1_048_576L);       // 1 MB, has a preview
        sparse(oar.resolve("big.tgz"), 6_291_456L);         // 6 MB, no preview
        sparse(oar.resolve("huge.tgz"), 88_080_384L);       // 84 MB, over the 80 MB cap
        Files.write(oar.resolve("images/lobby.jpg"), new byte[]{1, 2, 3});
    }

    private static void sparse(Path file, long size) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(size);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                    // best effort cleanup
                }
            });
        }
    }

    @Test
    void lists_scenes_ordered_by_name_with_their_cap_verdict_and_preview() throws Exception {
        mvc.perform(get("/api/authoring/scene-files"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
           .andExpect(jsonPath("$.maxMb", org.hamcrest.Matchers.is(80)))
           .andExpect(jsonPath("$.files", hasSize(3)))
           .andExpect(jsonPath("$.files[0].name").value("big.tgz"))
           .andExpect(jsonPath("$.files[0].allowed").value(true))
           .andExpect(jsonPath("$.files[0].preview").doesNotExist())
           .andExpect(jsonPath("$.files[1].name").value("huge.tgz"))
           .andExpect(jsonPath("$.files[1].allowed").value(false))
           .andExpect(jsonPath("$.files[1].preview").doesNotExist())
           .andExpect(jsonPath("$.files[2].name").value("lobby.tgz"))
           .andExpect(jsonPath("$.files[2].allowed").value(true))
           .andExpect(jsonPath("$.files[2].preview").value("lobby.jpg"));
    }

    @Test
    void serves_a_scene_preview_thumbnail_over_http() throws Exception {
        mvc.perform(get("/scene-images/lobby.jpg"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_JPEG))
           .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }
}
