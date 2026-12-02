package com.nosm.elearning.ariadne.scene;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {"ariadne.store=inmemory", "ariadne.oar.dir=target/test-scene-oar"})
@AutoConfigureMockMvc
@Import(SceneControllerTest.ConsoleStubConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class SceneControllerTest {

    @TestConfiguration
    static class ConsoleStubConfig {
        @Bean @Primary
        OpenSimConsole console() {
            return new FakeConsole();
        }
    }

    /** Hand-rolled stand-in for the console: merges add ONE object on the second show. */
    static final class FakeConsole implements OpenSimConsole {
        final List<String> commands = new ArrayList<>();
        int showCalls;
        RuntimeException failLoad;

        @Override public String command(String c) {
            commands.add(c);
            if (c.startsWith("show object pos")) {
                showCalls++;
                if (showCalls == 1) {
                    return "UUID : 11111111-1111-1111-1111-111111111111\n"
                         + "1 object(s) found in Ariadne Test Region\n";
                }
                return "UUID : 11111111-1111-1111-1111-111111111111\n"
                     + "UUID : 22222222-2222-2222-2222-222222222222\n"
                     + "2 object(s) found in Ariadne Test Region\n";
            }
            if (c.startsWith("load oar")) {
                if (failLoad != null) {
                    throw failLoad;
                }
                return "";
            }
            return "";
        }

        void reset() {
            commands.clear();
            showCalls = 0;
            failLoad = null;
        }
    }

    @Autowired MockMvc mvc;
    @Autowired OpenSimConsole console;
    @Autowired SceneLedger ledger;

    private FakeConsole fake() {
        return (FakeConsole) console;
    }

    @BeforeEach
    void seed_scene_folder() throws IOException {
        fake().reset();
        Path oar = Path.of("target/test-scene-oar");
        deleteTree(oar);
        Files.createDirectories(oar);
        try (RandomAccessFile raf = new RandomAccessFile(oar.resolve("lobby.oar").toFile(), "rw")) {
            raf.setLength(1_048_576L);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var s = Files.walk(root)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                }
            });
        }
    }

    @Test void load_returns_the_count_of_newly_merged_objects() throws Exception {
        mvc.perform(post("/api/scene/load")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"lobby.oar\"}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.loaded").value(1));
    }

    @Test void load_rejects_a_traversal_filename_with_422() throws Exception {
        mvc.perform(post("/api/scene/load")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"../evil.oar\"}"))
           .andExpect(status().is(422))
           .andExpect(jsonPath("$.error").exists());
        assertTrue(fake().commands.isEmpty(),
                "the console must receive no command when the name is rejected up front");
    }

    @Test void load_rejects_a_missing_archive_with_422() throws Exception {
        mvc.perform(post("/api/scene/load")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"ghost.oar\"}"))
           .andExpect(status().is(422))
           .andExpect(jsonPath("$.error").exists());
    }

    @Test void unload_replays_the_ledger_and_returns_deleted() throws Exception {
        ledger.write("lobby.oar", List.of(
                "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"));

        mvc.perform(post("/api/scene/unload")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"lobby.oar\"}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.deleted").value(2));
    }

    @Test void load_reports_502_when_the_console_is_unavailable() throws Exception {
        fake().failLoad = new ConsoleException("console down");

        mvc.perform(post("/api/scene/load")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"lobby.oar\"}"))
           .andExpect(status().isBadGateway())
           .andExpect(jsonPath("$.error").exists());
    }

    @Test void the_502_carries_the_console_reason_so_a_401_is_not_hidden() throws Exception {
        fake().failLoad = new ConsoleException("StartSession returned HTTP 401");

        mvc.perform(post("/api/scene/load")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"filename\":\"lobby.oar\"}"))
           .andExpect(status().isBadGateway())
           .andExpect(jsonPath("$.error")
                   .value("OpenSim console unavailable: StartSession returned HTTP 401"));
    }
}
