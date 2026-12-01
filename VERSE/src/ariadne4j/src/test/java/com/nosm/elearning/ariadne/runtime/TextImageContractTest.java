package com.nosm.elearning.ariadne.runtime;

import com.nosm.elearning.ariadne.authoring.MapStore;
import com.nosm.elearning.ariadne.authoring.NodeType;
import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole text-image slice over HTTP: publishing with the image mode on draws
 * a card per node into the instance image store, the store serves it back, and
 * the node XML carries a {@code textImage} element pointing at it. A later
 * revision rendered at a new width leaves the earlier revision's image alone,
 * and a mode of {@code off} publishes no image at all.
 *
 * <p>Both the settings file and the image store are redirected into
 * {@code target/} so the test never touches the operator's real instance; the
 * slug is distinct per method so the shared store never collides.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-textimage-settings.json",
    "ariadne.oar.dir=target/test-oar"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TextImageContractTest {

    @Autowired MockMvc mvc;
    @Autowired MapStore store;
    @Autowired SettingsStore settings;

    @Test
    void publishing_with_always_renders_the_card_and_the_node_xml_carries_it() throws Exception {
        settings.save(new InstanceSettings(Map.of(
                "textImageMode", "always", "textImageWidth", "512", "textImageSeconds", "6")));
        givenValidMap("chest-always-101");

        mvc.perform(post("/api/authoring/maps/chest-always-101/publish"))
           .andExpect(status().isOk());

        String xml = node("chest-always-101", 1);
        assertThat(xml).contains(
                "<textImage src=\"images/text/chest-always-101/1-2.png\" seconds=\"6\" />");

        mvc.perform(get("/images/text/chest-always-101/1-2.png"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));

        Path file = Path.of("target/test-oar/images/text/chest-always-101/1-2.png");
        assertThat(file).exists();
        assertThat(imageWidth(file)).isEqualTo(512);
        assertThat(imageHeight(file)).isEqualTo(512 * 3 / 4);
    }

    @Test
    void an_off_mode_publishes_no_image_and_the_xml_has_no_textImage() throws Exception {
        settings.save(new InstanceSettings(Map.of("textImageMode", "off")));
        givenValidMap("chest-off-101");

        mvc.perform(post("/api/authoring/maps/chest-off-101/publish"))
           .andExpect(status().isOk());

        assertThat(node("chest-off-101", 1)).doesNotContain("<textImage");
        assertThat(Path.of("target/test-oar/images/text/chest-off-101/1-2.png")).doesNotExist();
    }

    /**
     * The player cannot resolve a relative path, so once the operator says where
     * the instance is reachable from, the contract carries a full URL the
     * in-world controller can hand to {@code llSetTexture}.
     */
    @Test
    void a_media_base_url_makes_the_src_absolute() throws Exception {
        settings.save(new InstanceSettings(Map.of(
                "textImageMode", "always", "textImageWidth", "512",
                "mediaBaseUrl", "http://100.76.234.87:8080/ariadne")));
        givenValidMap("chest-base-101");

        mvc.perform(post("/api/authoring/maps/chest-base-101/publish"))
           .andExpect(status().isOk());

        assertThat(node("chest-base-101", 1)).contains("<textImage src=\""
                + "http://100.76.234.87:8080/ariadne/images/text/chest-base-101/1-2.png"
                + "\" seconds=\"6\" />");
        // The image itself is still served from the instance, not the base url.
        mvc.perform(get("/images/text/chest-base-101/1-2.png"))
           .andExpect(status().isOk());
    }

    @Test
    void a_later_revision_renders_at_the_new_width_and_leaves_the_earlier_image() throws Exception {
        settings.save(new InstanceSettings(Map.of(
                "textImageMode", "always", "textImageWidth", "512")));
        givenValidMap("chest-width-101");
        mvc.perform(post("/api/authoring/maps/chest-width-101/publish"));   // revision 2

        settings.save(new InstanceSettings(Map.of(
                "textImageMode", "always", "textImageWidth", "1024")));

        // The setting alone never rewrites what revision 2 already rendered.
        assertThat(node("chest-width-101", 1)).contains("images/text/chest-width-101/1-2.png");
        assertThat(imageWidth(Path.of("target/test-oar/images/text/chest-width-101/1-2.png")))
                .isEqualTo(512);

        mvc.perform(post("/api/authoring/maps/chest-width-101/publish"));   // revision 3

        assertThat(node("chest-width-101", 1)).contains("images/text/chest-width-101/1-3.png");
        assertThat(imageWidth(Path.of("target/test-oar/images/text/chest-width-101/1-3.png")))
                .isEqualTo(1024);
        assertThat(imageWidth(Path.of("target/test-oar/images/text/chest-width-101/1-2.png")))
                .isEqualTo(512);
    }

    private String node(String slug, int nodeId) throws Exception {
        return mvc.perform(get("/api/map/" + slug + "/node/" + nodeId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private void givenValidMap(String slug) {
        store.createMap(slug, "Chest pain", "author");
        store.createNode(slug, "Arrival", "Mr Bell is pale and sweating.", NodeType.START, 0, 0);
        store.createNode(slug, "Outcome", "The patient stabilises.", NodeType.END, 0, 0);
        store.addLink(slug, 1, 2, "Go on");
    }

    private static int imageWidth(Path file) {
        return read(file).getWidth();
    }

    private static int imageHeight(Path file) {
        return read(file).getHeight();
    }

    private static java.awt.image.BufferedImage read(Path file) {
        try {
            return ImageIO.read(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
