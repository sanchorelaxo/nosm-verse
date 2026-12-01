package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.render.TextImageService;
import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The publish-time render, driven by the settings in force at that moment: a
 * node on for image mode gets a card, a mode of {@code off} writes nothing, and
 * a publisher with no image store is inert.
 */
class TextImagePublisherTest {

    @TempDir Path root;

    private final InMemoryMapStore store = new InMemoryMapStore();

    @Test
    void render_writes_a_png_for_every_node_at_the_published_revision() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "Outcome", "Stable.", NodeType.END, 0, 0);
        int revision = store.publish("chest-pain-101").revision();

        TextImageService images = new TextImageService(root);
        TextImagePublisher publisher = new TextImagePublisher(store, settings(
                Map.of("textImageMode", "always", "textImageWidth", "512", "textImageScale", "medium")),
                images);

        publisher.render("chest-pain-101", revision);

        String first = images.url("chest-pain-101", 1, revision);
        assertThat(first).isEqualTo("images/text/chest-pain-101/1-" + revision + ".png");
        assertThat(images.url("chest-pain-101", 2, revision)).isNotEmpty();
        assertThat(root.resolve(first)).exists();
    }

    @Test
    void an_off_mode_renders_nothing() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        int revision = store.publish("chest-pain-101").revision();

        TextImageService images = new TextImageService(root);
        new TextImagePublisher(store, settings(Map.of("textImageMode", "off")), images)
                .render("chest-pain-101", revision);

        assertThat(images.url("chest-pain-101", 1, revision)).isEmpty();
    }

    @Test
    void a_disabled_publisher_is_inert() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        int revision = store.publish("chest-pain-101").revision();

        // A controller with no image store: the call must be a no-op, not a fault.
        TextImagePublisher.disabled().render("chest-pain-101", revision);

        assertThat(store.published("chest-pain-101", revision)).isPresent();
    }

    private static SettingsStore settings(Map<String, String> values) {
        return new SettingsStore() {
            @Override
            public InstanceSettings load() {
                return new InstanceSettings(values);
            }

            @Override
            public void save(InstanceSettings settings) {
                throw new UnsupportedOperationException("read-only test store");
            }
        };
    }
}
