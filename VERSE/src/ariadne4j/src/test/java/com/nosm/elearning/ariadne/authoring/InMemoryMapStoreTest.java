package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class InMemoryMapStoreTest {

    private final MapStore store = new InMemoryMapStore();

    @Test void create_makes_a_draft_at_revision_one_with_a_slug_and_no_start_node() {
        AuthoringMap m = store.createMap("Chest pain 101", "Rural ED triage", "ada@nosm.ca");
        assertThat(m.slug()).isEqualTo("chest-pain-101");
        assertThat(m.status()).isEqualTo(MapStatus.DRAFT);
        assertThat(m.revision()).isEqualTo(1);
        assertThat(m.startNodeId()).isNull();
        assertThat(m.current()).isFalse();
    }

    @Test void a_taken_slug_is_a_conflict() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        assertThatThrownBy(() -> store.createMap("Chest pain 101", "", "ada@nosm.ca"))
            .isInstanceOf(AuthoringException.class)
            .hasFieldOrPropertyWithValue("status", 409)
            .hasMessageContaining("chest-pain-101");
    }

    @Test void rename_keeps_the_slug() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        AuthoringMap m = store.renameMap("chest-pain-101", "Chest pain triage");
        assertThat(m.name()).isEqualTo("Chest pain triage");
        assertThat(m.slug()).isEqualTo("chest-pain-101");
    }

    @Test void list_includes_drafts_and_archiving_removes_one() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        store.createMap("Trauma 201", "", "ada@nosm.ca");
        store.archive("chest-pain-101");
        List<String> slugs = store.maps().stream().map(AuthoringMap::slug).toList();
        assertThat(slugs).containsExactly("trauma-201");
    }

    @Test void duplicate_makes_a_new_draft_under_a_new_slug() {
        store.createMap("Chest pain 101", "", "ada@nosm.ca");
        AuthoringMap copy = store.duplicate("chest-pain-101", "Chest pain 101 copy");
        assertThat(copy.slug()).isEqualTo("chest-pain-101-copy");
        assertThat(copy.status()).isEqualTo(MapStatus.DRAFT);
        assertThat(copy.revision()).isEqualTo(1);
        assertThat(copy.id()).isNotEqualTo(store.map("chest-pain-101").orElseThrow().id());
    }

    @Test void an_unknown_slug_is_a_404() {
        assertThatThrownBy(() -> store.renameMap("nope", "x"))
            .isInstanceOf(AuthoringException.class)
            .hasFieldOrPropertyWithValue("status", 404);
    }

    @Test void deleting_a_link_renumbers_the_rest() {
        store.createMap("Chest pain 101", "", "author");
        store.createNode("chest-pain-101", "Arrival", "t", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "Radiation", "t", NodeType.MIDDLE, 0, 0);
        store.createNode("chest-pain-101", "ECG", "t", NodeType.END, 0, 0);
        MapLink ask = store.addLink("chest-pain-101", 1, 2, "Ask about radiation");
        MapLink oxygen = store.addLink("chest-pain-101", 1, 3, "Start oxygen");
        MapLink ecg = store.addLink("chest-pain-101", 1, 3, "Order ECG");

        store.deleteLink("chest-pain-101", oxygen.id());

        List<MapLink> remaining = store.links("chest-pain-101", 1);
        assertThat(remaining).extracting(MapLink::id).containsExactly(ask.id(), ecg.id());
        assertThat(remaining).extracting(MapLink::order).containsExactly(1, 2);
    }

    @Test void deleting_a_node_that_was_a_target_renumbers_the_survivors() {
        store.createMap("Chest pain 101", "", "author");
        store.createNode("chest-pain-101", "Arrival", "t", NodeType.START, 0, 0);
        store.createNode("chest-pain-101", "Radiation", "t", NodeType.MIDDLE, 0, 0);
        store.createNode("chest-pain-101", "ECG", "t", NodeType.END, 0, 0);
        MapLink a = store.addLink("chest-pain-101", 1, 3, "Ask about radiation");
        store.addLink("chest-pain-101", 1, 2, "Start oxygen");
        MapLink c = store.addLink("chest-pain-101", 1, 3, "Order ECG");

        // Node 2 is only a target of the middle link; deleting it (confirmed)
        // drops that link and must leave the survivors of node 1 contiguous.
        store.deleteNode("chest-pain-101", 2, true);

        List<MapLink> remaining = store.links("chest-pain-101", 1);
        assertThat(remaining).extracting(MapLink::id).containsExactly(a.id(), c.id());
        assertThat(remaining).extracting(MapLink::order).containsExactly(1, 2);
    }
}
