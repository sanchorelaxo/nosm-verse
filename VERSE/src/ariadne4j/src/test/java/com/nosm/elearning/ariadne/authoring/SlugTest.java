package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlugTest {

    @Test
    void a_name_becomes_lowercase_hyphenated() {
        assertThat(Slug.of("Chest pain 101")).isEqualTo("chest-pain-101");
    }

    @Test
    void punctuation_and_runs_collapse_to_one_hyphen() {
        assertThat(Slug.of("Chest pain 101 copy")).isEqualTo("chest-pain-101-copy");
        assertThat(Slug.of("Mr  Bell's  chest!")).isEqualTo("mr-bell-s-chest");
    }

    @Test
    void leading_and_trailing_separators_are_trimmed() {
        assertThat(Slug.of("  Chest Pain  ")).isEqualTo("chest-pain");
    }

    @Test
    void a_non_ascii_letter_is_dropped_through_its_separator() {
        assertThat(Slug.of("Chest caf\u00e9")).isEqualTo("chest-caf");
    }
}
