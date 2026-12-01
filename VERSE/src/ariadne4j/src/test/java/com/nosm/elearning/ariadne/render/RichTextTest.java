package com.nosm.elearning.ariadne.render;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RichTextTest {

    @Test
    void sanitize_keeps_safe_inline_tags() {
        assertThat(RichText.sanitize("A <b>sharp</b> pain, <i>left</i> arm"))
                .isEqualTo("A <b>sharp</b> pain, <i>left</i> arm");
    }

    @Test
    void sanitize_strips_script_with_its_content_and_event_attributes() {
        assertThat(RichText.sanitize("Hello <script>alert(1)</script> <b onclick=\"x\">world</b>"))
                .isEqualTo("Hello  <b>world</b>");
    }

    @Test
    void sanitize_keeps_only_a_valid_colour_on_span() {
        assertThat(RichText.sanitize("<span style=\"color:#ff0000\">red</span>"))
                .isEqualTo("<span style=\"color:#ff0000\">red</span>");
        assertThat(RichText.sanitize("<span style=\"font-size:20px;color:#00ff00\">x</span>"))
                .isEqualTo("<span style=\"color:#00ff00\">x</span>");
        assertThat(RichText.sanitize("<span style=\"font-size:20px\">x</span>"))
                .isEqualTo("x");
    }

    @Test
    void sanitize_normalizes_paragraphs_and_drops_unknown_tags() {
        assertThat(RichText.sanitize("<p>one</p><p>two</p>"))
                .isEqualTo("<br/>one<br/>two");
        assertThat(RichText.sanitize("<div>plain</div>"))
                .isEqualTo("plain");
    }

    @Test
    void sanitize_closes_unbalanced_tags_and_passes_plain_text_through() {
        assertThat(RichText.sanitize("<b>bold")).isEqualTo("<b>bold</b>");
        assertThat(RichText.sanitize("Mr Bell is pale and sweating."))
                .isEqualTo("Mr Bell is pale and sweating.");
        assertThat(RichText.sanitize(null)).isEmpty();
        assertThat(RichText.sanitize("")).isEmpty();
    }

    @Test
    void plain_strips_tags_and_decodes_entities() {
        assertThat(RichText.plain("A <b>sharp</b> pain &amp; pressure"))
                .isEqualTo("A sharp pain & pressure");
        assertThat(RichText.plain("<ul><li>one</li><li>two</li></ul>"))
                .isEqualTo("onetwo");
        assertThat(RichText.plain(null)).isEmpty();
    }

    @Test
    void parse_marks_bold_italic_underline_and_colour() {
        List<Inline> runs = RichText.parse(
                "A <b>bold</b> <i><u>both</u></i> <span style=\"color:#ff0000\">red</span>");

        assertThat(runs).hasSize(6);
        assertThat(runs.get(0)).isEqualTo(new Inline("A ", false, false, false, 0, false, null));
        assertThat(runs.get(1)).isEqualTo(new Inline("bold", true, false, false, 0, false, null));
        assertThat(runs.get(2)).isEqualTo(new Inline(" ", false, false, false, 0, false, null));
        assertThat(runs.get(3)).isEqualTo(new Inline("both", false, true, true, 0, false, null));
        assertThat(runs.get(4)).isEqualTo(new Inline(" ", false, false, false, 0, false, null));
        assertThat(runs.get(5)).isEqualTo(new Inline("red", false, false, false, 0xFF0000, false, null));
    }

    @Test
    void parse_turns_line_breaks_into_a_following_run() {
        List<Inline> runs = RichText.parse("a<br/>b");
        assertThat(runs).hasSize(2);
        assertThat(runs.get(0).text()).isEqualTo("a");
        assertThat(runs.get(1).text()).isEqualTo("b");
        assertThat(runs.get(1).lineBreak()).isTrue();
        assertThat(runs.get(0).lineBreak()).isFalse();
    }

    @Test
    void parse_bullets_unordered_and_numbers_ordered_lists() {
        List<Inline> bullets = RichText.parse("<ul><li>one</li><li>two</li></ul>");
        assertThat(bullets).hasSize(2);
        assertThat(bullets.get(0).bullet()).isEqualTo("\u2022 ");
        assertThat(bullets.get(1).bullet()).isEqualTo("\u2022 ");
        assertThat(bullets.get(0).lineBreak()).isTrue();

        List<Inline> numbered = RichText.parse("<ol><li>x</li><li>y</li></ol>");
        assertThat(numbered).hasSize(2);
        assertThat(numbered.get(0).bullet()).isEqualTo("1. ");
        assertThat(numbered.get(1).bullet()).isEqualTo("2. ");
    }
}
