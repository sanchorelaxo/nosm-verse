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
    "ariadne.iars.dir=target/test-iars",
    "ariadne.settings.file=target/test-settings-bundles.json"
})
@AutoConfigureMockMvc
class BundleFilesControllerTest {

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void seed_bundle_folder_and_settings() throws IOException {
        Path settings = Path.of("target/test-settings-bundles.json");
        Files.createDirectories(settings.getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), settings,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        Path iars = Path.of("target/test-iars");
        deleteTree(iars);
        Files.createDirectories(iars.resolve("images"));
        sparse(iars.resolve("bakery.iar"), 1_048_576L);       // 1 MB, has a preview
        sparse(iars.resolve("huge pack.iar"), 25_165_824L);   // 24 MB, over the 20 MB cap
        sparse(iars.resolve("loose.oar"), 1_048_576L);        // other lane, ignored
        Files.write(iars.resolve("images/bakery.jpg"), new byte[]{4, 5, 6});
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
    void lists_bundles_ordered_by_name_with_their_cap_verdict_and_preview() throws Exception {
        mvc.perform(get("/api/authoring/bundle-files"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
           .andExpect(jsonPath("$.maxMb", org.hamcrest.Matchers.is(20)))
           .andExpect(jsonPath("$.files", hasSize(2)))
           .andExpect(jsonPath("$.files[0].name").value("bakery.iar"))
           .andExpect(jsonPath("$.files[0].allowed").value(true))
           .andExpect(jsonPath("$.files[0].preview").value("bakery.jpg"))
           .andExpect(jsonPath("$.files[1].name").value("huge pack.iar"))
           .andExpect(jsonPath("$.files[1].allowed").value(false))
           .andExpect(jsonPath("$.files[1].preview").doesNotExist());
    }

    @Test
    void serves_a_bundle_preview_thumbnail_over_http() throws Exception {
        mvc.perform(get("/bundle-images/bakery.jpg"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_JPEG))
           .andExpect(content().bytes(new byte[]{4, 5, 6}));
    }
}
