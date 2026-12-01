package com.nosm.elearning.ariadne.render;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.nosm.elearning.ariadne.render.TextImageService.Card;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The publish-time half of the text-image feature: each node that is on for
 * image mode gets one 4:3 PNG written at {@code images/text/&lt;slug&gt;/&lt;nodeId&gt;-&lt;revision&gt;.png},
 * and the url a node reports is exactly that path, present only once the file
 * exists.
 *
 * <p>A published revision is immutable: rendering a later revision never
 * rewrites or repoints an earlier one, so a setting change only ever shows up
 * on revisions published after it. The {@link TextImageService#disabled()}
 * instance writes and serves nothing, which is how a store with no image root
 * stays inert.
 */
class TextImageServiceTest {

    @TempDir Path root;

    private TextImageService service;

    @BeforeEach
    void setUp() {
        service = new TextImageService(root);
    }

    @Test
    void publish_writes_one_4_by_3_png_per_card_at_the_revision_path() throws Exception {
        int written = service.publish("chest-pain-101", 3,
                List.of(new Card(12, "Chest pain", "Mr Bell is pale. <b>Order an ECG.</b>",
                        List.of("Ask about radiation", "Start oxygen"))),
                "always", 1024, TextScale.MEDIUM);

        assertThat(written).isEqualTo(1);
        Path file = root.resolve("images/text/chest-pain-101/12-3.png");
        assertThat(file).exists();
        BufferedImage image = ImageIO.read(file.toFile());
        assertThat(image.getWidth()).isEqualTo(1024);
        assertThat(image.getHeight()).isEqualTo(1024 * 3 / 4);
        assertThat(service.url("chest-pain-101", 12, 3))
                .isEqualTo("images/text/chest-pain-101/12-3.png");
    }

    @Test
    void an_off_mode_writes_nothing_and_the_url_stays_empty() {
        int written = service.publish("chest-pain-101", 3,
                List.of(new Card(12, "Chest pain", "Mr Bell is pale.", List.of())),
                "off", 1024, TextScale.MEDIUM);

        assertThat(written).isZero();
        assertThat(root.resolve("images/text/chest-pain-101/12-3.png")).doesNotExist();
        assertThat(service.url("chest-pain-101", 12, 3)).isEmpty();
    }

    @Test
    void url_is_empty_for_an_unrendered_revision() {
        assertThat(service.url("chest-pain-101", 12, 3)).isEmpty();
    }

    @Test
    void a_later_revision_renders_at_its_own_width_and_leaves_the_earlier_file() {
        publishOne(3, 1024);
        publishOne(4, 2048);

        assertThat(imageWidth(root.resolve("images/text/chest-pain-101/12-3.png"))).isEqualTo(1024);
        assertThat(imageWidth(root.resolve("images/text/chest-pain-101/12-4.png"))).isEqualTo(2048);
        assertThat(service.url("chest-pain-101", 12, 3))
                .isEqualTo("images/text/chest-pain-101/12-3.png");
        assertThat(service.url("chest-pain-101", 12, 4))
                .isEqualTo("images/text/chest-pain-101/12-4.png");
    }

    @Test
    void a_card_with_no_text_is_not_rendered() {
        int written = service.publish("chest-pain-101", 3,
                List.of(new Card(12, "Chest pain", "", List.of())),
                "always", 512, TextScale.MEDIUM);

        assertThat(written).isZero();
        assertThat(service.url("chest-pain-101", 12, 3)).isEmpty();
    }

    @Test
    void a_disabled_service_never_writes_or_serves_an_image() {
        TextImageService disabled = TextImageService.disabled();

        assertThat(disabled.publish("chest-pain-101", 3,
                List.of(new Card(12, "Chest pain", "Mr Bell is pale.", List.of())),
                "always", 512, TextScale.MEDIUM)).isZero();
        assertThat(disabled.url("chest-pain-101", 12, 3)).isEmpty();
    }

    private void publishOne(int revision, int width) {
        service.publish("chest-pain-101", revision,
                List.of(new Card(12, "Chest pain", "Mr Bell is pale and sweating.", List.of())),
                "always", width, TextScale.MEDIUM);
    }

    private static int imageWidth(Path file) {
        try {
            return ImageIO.read(file.toFile()).getWidth();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
