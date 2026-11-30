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
}
