package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The map validator: every fault is collected in one pass, not abandoned at the
 * first, and every error that concerns a node names it. The validator is a pure
 * function over a {@link DraftMap} plus the live {@code maxOptions} and
 * {@code textImageMode}, so the tests drive it with a fake {@link SettingsStore}
 * and hand-built drafts rather than the endpoints; the last two tests exercise
 * the store's {@code draft} read and the validate route's controller logic
 * end-to-end without a Spring context.
 */
class MapValidatorTest {

    @Test void a_map_with_no_start_node_is_reported() {
        DraftMap d = draftWith(map(null), nodes(node(1, NodeType.MIDDLE)), links());
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).extracting(ValidationError::code).contains("no-start-node");
    }

    @Test void a_node_not_reachable_from_the_start_is_unreachable() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START), node(2, NodeType.MIDDLE)),
            links()
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).filteredOn(e -> e.code().equals("unreachable-node"))
            .extracting(ValidationError::nodeId).containsExactly(2);
    }

    @Test void a_middle_node_with_no_outgoing_link_is_a_dead_end() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START), node(2, NodeType.MIDDLE), node(3, NodeType.END)),
            links(link(1, 1, 2, 1))
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).filteredOn(e -> e.code().equals("dead-end-node"))
            .extracting(ValidationError::nodeId).containsExactly(2);
    }

    @Test void a_node_with_more_visible_links_than_max_options_is_flagged() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START), node(2, NodeType.END)),
            links(link(1, 1, 2, 1), link(2, 1, 2, 2), link(3, 1, 2, 3))
        );
        List<ValidationError> errors = validator(2, "off").validate(d);
        assertThat(errors).filteredOn(e -> e.code().equals("too-many-options"))
            .extracting(ValidationError::nodeId).containsExactly(1);
    }

    @Test void text_over_the_budget_is_flagged_only_when_the_mode_is_off() {
        String tooLong = "a".repeat(68);
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START, tooLong), node(2, NodeType.END)),
            links(link(1, 1, 2, 1))
        );
        assertThat(validator(MapStatus.DRAFT, "off").validate(d))
            .filteredOn(e -> e.code().equals("text-too-long"))
            .extracting(ValidationError::nodeId).containsExactly(1);
        assertThat(validator(MapStatus.DRAFT, "auto").validate(d))
            .extracting(ValidationError::code).doesNotContain("text-too-long");
    }

    @Test void text_over_the_hard_limit_is_a_fault_in_any_mode() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START, "z".repeat(4001)), node(2, NodeType.END)),
            links(link(1, 1, 2, 1))
        );
        assertThat(validator(MapStatus.DRAFT, "off").validate(d))
            .filteredOn(e -> e.code().equals("text-over-limit"))
            .extracting(ValidationError::nodeId).containsExactly(1);
        assertThat(validator(MapStatus.DRAFT, "auto").validate(d))
            .filteredOn(e -> e.code().equals("text-over-limit"))
            .extracting(ValidationError::nodeId).containsExactly(1);
    }

    @Test void the_67_budget_measures_text_with_markup_removed() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START, "<b>" + "a".repeat(65) + "</b>"), node(2, NodeType.END)),
            links(link(1, 1, 2, 1))
        );
        assertThat(validator(MapStatus.DRAFT, "off").validate(d))
            .extracting(ValidationError::code).doesNotContain("text-too-long");
    }

    @Test void a_visible_link_to_an_absent_node_is_a_missing_target() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START)),
            links(link(1, 1, 99, 1))
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).filteredOn(e -> e.code().equals("missing-target"))
            .extracting(ValidationError::nodeId).containsExactly(1);
    }

    @Test void a_targetless_link_is_an_open_link_not_a_missing_target() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START), node(2, NodeType.END)),
            links(link(1, 1, null, 1), link(2, 1, 2, 2))
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).extracting(ValidationError::code).doesNotContain("missing-target");
    }

    @Test void deleting_a_link_leaves_no_order_gap_so_the_map_stays_publishable() {
        InMemoryMapStore store = new InMemoryMapStore();
        store.createMap("Chest pain 101", "", "author");
        store.createNode("chest-pain-101", "Arrival", "short text", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "ECG", "short text", NodeType.END, 0, 0);
        store.addLink("chest-pain-101", 1, 2, "Ask about radiation");
        MapLink middle = store.addLink("chest-pain-101", 1, 2, "Start oxygen");
        store.addLink("chest-pain-101", 1, 2, "Order ECG");
        store.deleteLink("chest-pain-101", middle.id());

        List<ValidationError> errors = validator(MapStatus.DRAFT, "off")
                .validate(store.draft("chest-pain-101").orElseThrow());
        assertThat(errors).extracting(ValidationError::code).doesNotContain("link-order-gap");
    }

    @Test void every_fault_is_reported_at_once_each_naming_its_node() {
        DraftMap d = draftWith(
            map(1),
            nodes(node(1, NodeType.START), node(2, NodeType.MIDDLE),
                  node(3, NodeType.MIDDLE), node(4, NodeType.END)),
            links(link(1, 1, 2, 1))   // 3 and 4 are unreachable; 2 is a dead end
        );
        List<ValidationError> errors = validator(MapStatus.DRAFT, "off").validate(d);
        assertThat(errors).extracting(ValidationError::code)
            .contains("unreachable-node", "dead-end-node");
        assertThat(errors).filteredOn(e -> e.code().equals("unreachable-node"))
            .extracting(ValidationError::nodeId).containsExactlyInAnyOrder(3, 4);
        assertThat(errors).filteredOn(e -> e.code().equals("dead-end-node"))
            .extracting(ValidationError::nodeId).containsExactly(2);
    }

    @Test void the_validate_route_returns_valid_false_with_the_errors() {
        InMemoryMapStore store = new InMemoryMapStore();
        store.createMap("Empty Map", "", "author");
        PublishController controller = new PublishController(store, validator(MapStatus.DRAFT, "off"),
                TextImagePublisher.disabled());
        PublishController.ValidationResult result = controller.validate("empty-map");
        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).extracting(ValidationError::code).contains("no-start-node");
    }

    @Test void the_validate_route_returns_valid_true_for_a_publishable_map() {
        InMemoryMapStore store = new InMemoryMapStore();
        AuthoringMap m = store.createMap("Good Map", "", "author");
        store.createNode(m.slug(), "Start", "Hello", NodeType.START, 0, 0);
        store.createNode(m.slug(), "End", "Bye", NodeType.END, 0, 0);
        store.addLink(m.slug(), 1, 2, "Go on");
        PublishController controller = new PublishController(store, validator(MapStatus.DRAFT, "off"),
                TextImagePublisher.disabled());
        PublishController.ValidationResult result = controller.validate(m.slug());
        assertThat(result.valid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    private DraftMap draftWith(AuthoringMap map, List<MapNode> nodes, List<MapLink> links) {
        return new DraftMap(map, nodes, links, new LinkedHashMap<>(),
                List.of(), new LinkedHashMap<>());
    }

    private AuthoringMap map(Integer start) {
        Instant now = Instant.now();
        return new AuthoringMap("m1", "test-map", "Test Map", "", start,
                MapStatus.DRAFT, 1, false, "author", now, now);
    }

    private MapNode node(int id, NodeType type) {
        return node(id, type, "short text");
    }

    private MapNode node(int id, NodeType type, String text) {
        return new MapNode(id, "m1", "Node " + id, text, type, 0, 0, false, 1, Instant.now());
    }

    private MapLink link(int id, int from, Integer to, int number) {
        return new MapLink(id, "m1", from, to, "Option", number, false, null, 0, false);
    }

    private List<MapNode> nodes(MapNode... nodes) {
        return List.of(nodes);
    }

    private List<MapLink> links(MapLink... links) {
        return List.of(links);
    }

    private MapValidator validator(MapStatus status, String mode) {
        return validator(9, mode);
    }

    private MapValidator validator(int maxOptions, String mode) {
        return new MapValidator(fakeSettings(maxOptions, mode));
    }

    private SettingsStore fakeSettings(int maxOptions, String mode) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("maxOptions", String.valueOf(maxOptions));
        values.put("textImageMode", mode);
        InstanceSettings settings = new InstanceSettings(values);
        return new SettingsStore() {
            @Override public InstanceSettings load() { return settings; }
            @Override public void save(InstanceSettings ignored) { }
        };
    }
}
