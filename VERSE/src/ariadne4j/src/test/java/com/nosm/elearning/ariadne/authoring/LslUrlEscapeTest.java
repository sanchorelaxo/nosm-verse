package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LslUrlEscapeTest {

    @Test
    void only_ascii_alphanumerics_survive_unescaped() {
        assertThat(LslUrlEscape.escaped("Arrival")).isEqualTo("Arrival");
        assertThat(LslUrlEscape.escaped("a-1_b.c~d")).isEqualTo("a%2D1%5Fb%2Ec%7Ed");
    }

    @Test
    void a_space_becomes_percent_twenty_and_an_ampersand_percent_two_six() {
        assertThat(LslUrlEscape.escaped("Mr Bell")).isEqualTo("Mr%20Bell");
        assertThat(LslUrlEscape.escaped("&")).isEqualTo("%26");
    }

    @Test
    void the_budget_counts_escaped_characters_not_raw_ones() {
        assertThat(LslUrlEscape.escapedLength(" ".repeat(34))).isEqualTo(102);
        assertThat(LslUrlEscape.fits67(" ".repeat(34))).isFalse();
    }

    @Test
    void sixty_seven_escaped_characters_is_the_last_accepted_length() {
        assertThat(LslUrlEscape.escapedLength("a".repeat(64) + "&")).isEqualTo(67);
        assertThat(LslUrlEscape.fits67("a".repeat(64) + "&")).isTrue();
        assertThat(LslUrlEscape.fits67("a".repeat(65) + "&")).isFalse();
    }
}
