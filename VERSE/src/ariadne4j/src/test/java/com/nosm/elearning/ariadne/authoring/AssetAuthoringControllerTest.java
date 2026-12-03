package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The ordered Ariadne asset surface under a node over HTTP: create with the type,
 * target and size rules, list in authoring order, reorder and delete. Assets are
 * child elements of a node and the order the author lists them in is the order
 * the controller dispatches them.
 *
 * <p>Every setup step goes through the real endpoints so the tests exercise the
 * routes in the order an author would. {@code @DirtiesContext} gives each method
 * a fresh {@code InMemoryMapStore} singleton, exactly as the node and link tests
 * need; the settings file is reseeded from the fixture so the shared Spring
 * context (same property set across the authoring tests) reads a known state.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json",
    "ariadne.oar.dir=target/test-oar",
    "ariadne.iars.dir=target/test-iars"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AssetAuthoringControllerTest {

    @Autowired MockMvc mvc;

    @Value("${ariadne.settings.file}")
    String settingsFile;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void seed_the_store_from_the_fixture() throws IOException, java.io.IOException {
        Files.createDirectories(Path.of(settingsFile).getParent());
        Files.copy(Path.of("src/test/resources/settings-test.json"), Path.of(settingsFile),
                   StandardCopyOption.REPLACE_EXISTING);
        seedSceneFolder();
        seedBundleFolder();
    }

    private void seedBundleFolder() throws IOException {
        Path iars = Path.of("target/test-iars");
        deleteTree(iars);
        Files.createDirectories(iars);
        sparse(iars.resolve("bakery.iar"), 1024L);
        sparse(iars.resolve("maxed.iar"), 1024L * 1024 * 20);
        sparse(iars.resolve("huge.iar"), 1024L * 1024 * 24);
    }


    private void seedSceneFolder() throws IOException {
        Path oar = Path.of("target/test-oar");
        deleteTree(oar);
        Files.createDirectories(oar);
        sparse(oar.resolve("lobby.oar"), 1024L);
        sparse(oar.resolve("limit.oar"), 80L * 1024 * 1024);   // exactly 80 MB, at the cap
        sparse(oar.resolve("huge.oar"), 84L * 1024 * 1024);    // over the 80 MB cap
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

    @Test void the_first_sl_asset_is_order_one() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLAnimation\",\"name\":\"wave\",\"value\":\"wave\",\"target\":\"obj-1\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", is(1)))
            .andExpect(jsonPath("$.order", is(1)))
            .andExpect(jsonPath("$.type", is("SLAnimation")))
            .andExpect(jsonPath("$.name", is("wave")))
            .andExpect(jsonPath("$.target", is("obj-1")));
    }

    @Test void assets_keep_authoring_order() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLAnimation\",\"name\":\"alpha\",\"value\":\"a\",\"target\":\"obj-1\"}")
            .andExpect(status().isCreated());
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"beta\",\"value\":\"b\",\"target\":\"obj-2\"}")
            .andExpect(status().isCreated());
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLObject\",\"name\":\"gamma\",\"value\":\"c\",\"target\":\"obj-3\"}")
            .andExpect(status().isCreated());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()", is(3)))
           .andExpect(jsonPath("$[0].name", is("alpha"))).andExpect(jsonPath("$[0].order", is(1)))
           .andExpect(jsonPath("$[1].name", is("beta"))).andExpect(jsonPath("$[1].order", is(2)))
           .andExpect(jsonPath("$[2].name", is("gamma"))).andExpect(jsonPath("$[2].order", is(3)));
    }

    @Test void an_unknown_type_is_refused_listing_the_valid_types() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Video\",\"name\":\"clip\",\"value\":\"x\",\"target\":\"obj-1\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("unknown asset type Video")))
            .andExpect(jsonPath("$.error", containsString(
                    "the SL* and VPD* library folders, plus VPDText, Scene and Bundle")));
    }

    @Test void a_corpus_folder_type_is_accepted() throws Exception {
        // SLTexture is a real corpus folder that the old hand-kept list refused.
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLTexture\",\"name\":\"wall\",\"value\":\"Stucco Pack\",\"target\":\"obj-1\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type", is("SLTexture")));
    }

    @Test void a_folder_without_the_prefix_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"_inbox\",\"name\":\"pack\",\"value\":\"Cottage\",\"target\":\"obj-1\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("unknown asset type _inbox")));
    }

    @Test void a_bundle_needs_no_target_and_mirrors_a_scene() throws Exception {
        givenMapWithNode("bundle-map");
        addAsset("bundle-map", 1,
                "{\"type\":\"Bundle\",\"name\":\"bakery\",\"value\":\"bakery.iar\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type", is("Bundle")))
            .andExpect(jsonPath("$.target", nullValue()))
            .andExpect(jsonPath("$.displace", is(false)));
    }

    @Test void a_bundle_must_name_an_archive_in_the_bundle_folder() throws Exception {
        givenMapWithNode("bundle-map");
        addAsset("bundle-map", 1,
                "{\"type\":\"Bundle\",\"name\":\"ghost\",\"value\":\"nowhere.iar\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("not in the bundle folder")));
    }

    @Test void a_bundle_over_the_cap_is_refused() throws Exception {
        givenMapWithNode("bundle-map");
        addAsset("bundle-map", 1,
                "{\"type\":\"Bundle\",\"name\":\"huge\",\"value\":\"huge.iar\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("exceeds the 20 MB cap")));
    }

    @Test void an_empty_value_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"monitor\",\"value\":\"\",\"target\":\"obj-1\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("the asset value is required")));
    }

    @Test void an_sl_asset_needs_a_target() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"monitor\",\"value\":\"beep\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("an SL asset needs a target")));
    }

    @Test void a_vpd_asset_needs_no_target_and_stores_a_null_one() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDText\",\"name\":\"notes\",\"value\":\"hello\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.order", is(1)))
            .andExpect(jsonPath("$.target", nullValue()));
    }

    @Test void a_scene_needs_no_target_and_stores_a_null_one() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Scene\",\"name\":\"lobby\",\"value\":\"lobby.oar\",\"displace\":true}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.order", is(1)))
            .andExpect(jsonPath("$.target", nullValue()))
            .andExpect(jsonPath("$.displace", is(true)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(jsonPath("$[0].displace", is(true)));
    }

    @Test void a_scene_asset_defaults_displace_to_false() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Scene\",\"name\":\"lobby\",\"value\":\"lobby.oar\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.displace", is(false)));
    }

    @Test void a_scene_must_name_a_file_in_the_scene_folder() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Scene\",\"name\":\"ghost\",\"value\":\"nowhere.oar\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("scene file nowhere.oar is not in the scene folder")));
    }

    @Test void a_scene_over_the_cap_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Scene\",\"name\":\"huge\",\"value\":\"huge.oar\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("scene huge.oar exceeds the 80 MB cap")));
    }

    @Test void a_scene_at_exactly_the_cap_is_accepted() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"Scene\",\"name\":\"limit\",\"value\":\"limit.oar\",\"displace\":true}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.order", is(1)))
            .andExpect(jsonPath("$.target", nullValue()))
            .andExpect(jsonPath("$.displace", is(true)));
    }

    @Test void a_second_screen_media_asset_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDImage\",\"name\":\"ecg\",\"value\":\"http://media.example/ecg.jpg\"}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.order", is(1)));
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDImage\",\"name\":\"cxr\",\"value\":\"http://media.example/cxr.jpg\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("only one screen media asset")));
    }

    @Test void a_vpd_image_keeps_the_parcel_url_verbatim() throws Exception {
        givenMapWithNode("chest-pain-101");
        String url = "http://media.example/ecg.jpg?size=full&tint=none";
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDImage\",\"name\":\"ecg\",\"value\":\"" + url + "\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.value", is(url)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(jsonPath("$[0].value", is(url)));
    }

    @Test void the_thirteenth_asset_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        for (int i = 0; i < 12; i++) {
            addAsset("chest-pain-101", 1,
                    "{\"type\":\"VPDText\",\"name\":\"note" + i + "\",\"value\":\"text\"}")
                .andExpect(status().isCreated());
        }
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDText\",\"name\":\"overflow\",\"value\":\"text\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("a node may hold at most twelve assets")));
    }

    @Test void a_name_over_sixty_four_characters_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDText\",\"name\":\"" + "n".repeat(65) + "\",\"value\":\"text\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("the asset name may not exceed 64 characters")));
    }

    @Test void a_value_over_one_thousand_and_twenty_four_characters_is_refused() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAsset("chest-pain-101", 1,
                "{\"type\":\"VPDText\",\"name\":\"note\",\"value\":\"" + "v".repeat(1025) + "\"}")
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error", containsString("the asset value may not exceed 1024 characters")));
    }

    @Test void removing_the_first_of_three_renumbers_the_rest() throws Exception {
        givenMapWithNode("chest-pain-101");
        int a = addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLAnimation\",\"name\":\"alpha\",\"value\":\"a\",\"target\":\"obj-1\"}");
        int b = addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"beta\",\"value\":\"b\",\"target\":\"obj-2\"}");
        int c = addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLObject\",\"name\":\"gamma\",\"value\":\"c\",\"target\":\"obj-3\"}");
        mvc.perform(delete("/api/authoring/maps/chest-pain-101/nodes/1/assets/" + a))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(jsonPath("$.length()", is(2)))
           .andExpect(jsonPath("$[0].id", is(b))).andExpect(jsonPath("$[0].order", is(1)))
           .andExpect(jsonPath("$[1].id", is(c))).andExpect(jsonPath("$[1].order", is(2)));
    }

    @Test void reorder_keeps_ids_and_swaps_the_order() throws Exception {
        givenMapWithNode("chest-pain-101");
        int a = addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLAnimation\",\"name\":\"alpha\",\"value\":\"a\",\"target\":\"obj-1\"}");
        int b = addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"beta\",\"value\":\"b\",\"target\":\"obj-2\"}");
        mvc.perform(patch("/api/authoring/maps/chest-pain-101/nodes/1/assets/reorder")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[" + b + "," + a + "]}"))
           .andExpect(status().isOk());
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(jsonPath("$[0].id", is(b))).andExpect(jsonPath("$[0].order", is(1)))
           .andExpect(jsonPath("$[1].id", is(a))).andExpect(jsonPath("$[1].order", is(2)));
    }

    @Test void a_duplicate_copies_assets_with_fresh_per_map_ids_and_keeps_the_source() throws Exception {
        givenMapWithNode("chest-pain-101");
        addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLAnimation\",\"name\":\"alpha\",\"value\":\"a\",\"target\":\"obj-1\"}");
        addAssetId("chest-pain-101", 1,
                "{\"type\":\"SLSound\",\"name\":\"beta\",\"value\":\"b\",\"target\":\"obj-2\"}");
        mvc.perform(post("/api/authoring/maps/chest-pain-101/duplicate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"chest-pain-101 copy\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.slug", is("chest-pain-101-copy")));
        // The copy renumbers from 1 and preserves the authoring order and values.
        mvc.perform(get("/api/authoring/maps/chest-pain-101-copy/nodes/1/assets"))
           .andExpect(jsonPath("$.length()", is(2)))
           .andExpect(jsonPath("$[0].order", is(1))).andExpect(jsonPath("$[0].type", is("SLAnimation")))
           .andExpect(jsonPath("$[0].target", is("obj-1")))
           .andExpect(jsonPath("$[1].order", is(2))).andExpect(jsonPath("$[1].type", is("SLSound")))
           .andExpect(jsonPath("$[1].target", is("obj-2")));
        // Adding to the copy allocates a fresh id and never touches the source.
        addAsset("chest-pain-101-copy", 1,
                "{\"type\":\"VPDText\",\"name\":\"extra\",\"value\":\"text\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", is(3)));
        mvc.perform(get("/api/authoring/maps/chest-pain-101/nodes/1/assets"))
           .andExpect(jsonPath("$.length()", is(2)));
    }

    private ResultActions addAsset(String slug, int nodeId, String body) throws Exception {
        return mvc.perform(post("/api/authoring/maps/" + slug + "/nodes/" + nodeId + "/assets")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int addAssetId(String slug, int nodeId, String body) throws Exception {
        String json = addAsset(slug, nodeId, body)
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asInt();
    }

    private void givenMapWithNode(String slug) throws Exception {
        givenMap(slug);
        givenStart(slug, "Mr Bell, 58.");
    }

    private void givenMap(String slug) throws Exception {
        mvc.perform(post("/api/authoring/maps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + slug + "\",\"summary\":\"Rural ED triage\"}"))
           .andExpect(status().isCreated());
    }

    private void givenStart(String slug, String text) throws Exception {
        mvc.perform(post("/api/authoring/maps/" + slug + "/nodes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Node\",\"text\":\"" + text + "\",\"type\":\"START\",\"x\":0,\"y\":0}"))
           .andExpect(status().isCreated());
    }
}
