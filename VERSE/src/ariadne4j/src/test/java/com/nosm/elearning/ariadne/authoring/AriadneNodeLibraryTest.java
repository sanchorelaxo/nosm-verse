package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.runtime.CounterView;
import com.nosm.elearning.ariadne.runtime.NodeView;
import com.nosm.elearning.ariadne.runtime.NodeXmlWriter;
import com.nosm.elearning.ariadne.runtime.OptionLink;
import com.nosm.elearning.ariadne.render.TextImageService;
import com.nosm.elearning.ariadne.render.TextScale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The runtime read side of the authoring slice: the node the in-world
 * controller is served comes from the published revision, its links are filtered
 * by per-session counters and renumbered with no gap, a visible counter rides on
 * the node XML and a hidden one never does, and a node's effects apply once per
 * session on first visit.
 *
 * <p>A plain unit test: the store and session counters are the only
 * collaborators, so no Spring context is started and no test touches MongoDB.
 */
class AriadneNodeLibraryTest {

    @TempDir Path root;

    private final MapStore store = new InMemoryMapStore();
    private final SessionCounters sessions = new SessionCounters();
    private final AriadneNodeLibrary library = new AriadneNodeLibrary(store, sessions);
    private final NodeXmlWriter writer = new NodeXmlWriter();

    @Test void a_published_map_node_reads_back_with_its_links_numbered() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "Radiation", "Ask about radiation.", NodeType.MIDDLE, 0, 0);
        store.createNode("chest-pain-101", "Oxygen", "Start oxygen.", NodeType.MIDDLE, 0, 0);
        store.addLink("chest-pain-101", 1, 2, "Ask about radiation");
        store.addLink("chest-pain-101", 1, 3, "Start oxygen");
        store.publish("chest-pain-101");

        NodeView view = library.publishedNode("chest-pain-101", 1, "9f2c41").orElseThrow();

        assertThat(view.links()).extracting(OptionLink::label)
                .containsExactly("Ask about radiation", "Start oxygen");
        assertThat(view.links()).extracting(OptionLink::id).containsExactly(1, 2);
        String xml = writer.toXml(view, "9f2c41", 9);
        assertThat(xml).contains("count=\"2\"");
        assertThat(xml).contains("number=\"1\"").contains("number=\"2\"");
    }

    @Test void a_failing_condition_drops_the_link_and_renumbers_the_rest() {
        givenPublishedMapWithCondition("chest-pain-101");

        // First visit in a fresh session: the counter is still 0, so the guarded
        // option is dropped and the survivor renumbers to 1.
        NodeView first = library.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();
        assertThat(first.links()).extracting(OptionLink::label).containsExactly("Ask about radiation");
        String firstXml = writer.toXml(first, "session-1", 9);
        assertThat(firstXml).contains("count=\"1\"");
        assertThat(firstXml).contains("number=\"1\"");

        // Second visit in the same session: the node's effect has landed, so the
        // condition holds and both options are offered, numbered 1 and 2.
        NodeView second = library.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();
        assertThat(second.links()).extracting(OptionLink::label)
                .containsExactly("Give aspirin", "Ask about radiation");
        String secondXml = writer.toXml(second, "session-1", 9);
        assertThat(secondXml).contains("count=\"2\"");
        assertThat(secondXml).contains("number=\"1\"").contains("number=\"2\"");
    }

    @Test void a_visible_counter_rides_on_the_node_xml() {
        givenPublishedMapWithCounter("chest-pain-101");

        NodeView view = library.publishedNode("chest-pain-101", 1, "9f2c41").orElseThrow();

        assertThat(view.counters()).extracting(CounterView::name).containsExactly("aspirin_given");
        String xml = writer.toXml(view, "9f2c41", 9);
        assertThat(xml).contains("aspirin_given");
        assertThat(xml).contains("value=\"0\"");
        assertThat(xml).contains("out_of=\"1\"");
    }

    @Test void a_hidden_counter_is_never_emitted() {
        givenPublishedMapWithCounter("chest-pain-101");

        NodeView view = library.publishedNode("chest-pain-101", 1, "9f2c41").orElseThrow();

        String xml = writer.toXml(view, "9f2c41", 9);
        assertThat(xml).doesNotContain("internal_score");
    }

    @Test void a_node_effect_applies_once_per_session() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.createCounter("chest-pain-101", "aspirin_given", 0, true, 1);
        store.setNodeEffect("chest-pain-101", 1, "aspirin_given", 1);
        store.publish("chest-pain-101");

        NodeView visitedOnce = library.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();
        assertThat(visitedOnce.counters()).extracting(CounterView::value).containsExactly(1);

        // A second visit in the same session must not increment again.
        NodeView visitedTwice = library.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();
        assertThat(visitedTwice.counters()).extracting(CounterView::value).containsExactly(1);

        // A different session starts fresh and applies the effect once.
        NodeView otherSession = library.publishedNode("chest-pain-101", 1, "session-2").orElseThrow();
        assertThat(otherSession.counters()).extracting(CounterView::value).containsExactly(1);
    }

    @Test void a_published_node_carries_the_url_of_its_rendered_text_image() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        int revision = store.publish("chest-pain-101").revision();

        TextImageService images = new TextImageService(root);
        images.publish("chest-pain-101", revision,
                List.of(new TextImageService.Card(1, "Arrival", "Mr Bell, 58.", List.of())),
                "always", 512, TextScale.MEDIUM);
        AriadneNodeLibrary withImages = new AriadneNodeLibrary(store, sessions, images);

        NodeView view = withImages.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();

        assertThat(view.textImageUrl())
                .isEqualTo("images/text/chest-pain-101/1-" + revision + ".png");
    }

    @Test void a_node_with_no_rendered_image_reports_no_url() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.publish("chest-pain-101");

        NodeView view = library.publishedNode("chest-pain-101", 1, "session-1").orElseThrow();

        assertThat(view.textImageUrl()).isNull();
    }

    @Test void an_unpublished_map_slug_serves_no_node() {
        store.createMap("trauma-201", "Trauma", "author");
        store.createNode("trauma-201", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.publish("trauma-201");
        store.unpublish("trauma-201");

        assertThat(library.publishedNode("trauma-201", 1, "session-1")).isEmpty();
    }

    @Test void current_map_slug_requires_current_and_published() {
        store.createMap("chest-pain-101", "Chest pain", "author");
        store.createNode("chest-pain-101", "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.publish("chest-pain-101");
        store.setCurrent("chest-pain-101");
        assertThat(library.currentMapSlug()).contains("chest-pain-101");

        store.unpublish("chest-pain-101");
        assertThat(library.currentMapSlug()).isEmpty();
    }

    /**
     * A map whose start node applies a +1 effect to {@code aspirin_given} and
     * holds two links: a guarded "Give aspirin" (offered only when the counter is
     * positive) added first, so its drop forces the survivor to renumber.
     */
    private void givenPublishedMapWithCondition(String slug) {
        store.createMap(slug, "Chest pain", "author");
        store.createNode(slug, "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.createNode(slug, "Radiation", "Ask about radiation.", NodeType.MIDDLE, 0, 0);
        store.createNode(slug, "Give aspirin", "Give aspirin.", NodeType.MIDDLE, 0, 0);
        store.createCounter(slug, "aspirin_given", 0, true, 1);
        store.setNodeEffect(slug, 1, "aspirin_given", 1);
        MapLink guarded = store.addLink(slug, 1, 3, "Give aspirin");
        store.addLink(slug, 1, 2, "Ask about radiation");
        store.setLinkCondition(slug, guarded.id(), "aspirin_given", ConditionOp.GT, 0);
        store.publish(slug);
    }

    /**
     * A map with one visible counter ({@code aspirin_given}) and one hidden
     * counter ({@code internal_score}); the start node's effect touches only the
     * hidden one, so the visible counter still reads its start value.
     */
    private void givenPublishedMapWithCounter(String slug) {
        store.createMap(slug, "Chest pain", "author");
        store.createNode(slug, "Arrival", "Mr Bell, 58.", NodeType.START, 0, 0);
        store.createCounter(slug, "aspirin_given", 0, true, 1);
        store.createCounter(slug, "internal_score", 0, false, 0);
        store.setNodeEffect(slug, 1, "internal_score", 1);
        store.publish(slug);
    }
}
