package com.nosm.elearning.ariadne.render;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextCardRendererTest {

    private static final String BODY = "Mr Bell is pale and sweating. The pain radiates down the "
            + "left arm and into the jaw. <b>Order an ECG now.</b>";

    @Test
    void render_is_4_by_3_for_each_legal_width() {
        for (int width : List.of(512, 1024, 2048)) {
            BufferedImage image = TextCardRenderer.render("Chest pain", BODY, List.of(), width, TextScale.MEDIUM);
            assertThat(image.getWidth()).isEqualTo(width);
            assertThat(image.getHeight()).isEqualTo(width * 3 / 4);
        }
    }

    @Test
    void layout_keeps_body_within_the_card() {
        String longBody = "a sudden severe chest pain ".repeat(60);
        TextCardRenderer.Layout layout =
                TextCardRenderer.layout("Chest pain", longBody, List.of(), 1024, TextScale.MEDIUM);

        assertThat(layout.bodyPoints()).isGreaterThanOrEqualTo(TextCardRenderer.MIN_BODY_POINTS);
        for (TextCardRenderer.Line line : layout.bodyLines()) {
            assertThat(line.left()).isGreaterThanOrEqualTo(0);
            assertThat(line.right()).isLessThanOrEqualTo(layout.width());
            assertThat(line.right() - line.left()).isLessThanOrEqualTo(layout.bodyWidth());
            assertThat(line.top()).isGreaterThanOrEqualTo(0);
            assertThat(line.bottom()).isLessThanOrEqualTo(layout.height());
        }
    }

    @Test
    void three_links_draw_in_one_column_and_four_in_two() {
        TextCardRenderer.Layout oneCol = TextCardRenderer.layout("Chest pain", BODY,
                List.of("Ask about radiation", "Start oxygen", "Order ECG"), 1024, TextScale.MEDIUM);
        assertThat(oneCol.linkColumns()).isEqualTo(1);

        TextCardRenderer.Layout twoCol = TextCardRenderer.layout("Chest pain", BODY,
                List.of("Ask about radiation", "Start oxygen", "Order ECG", "Call the senior"),
                1024, TextScale.MEDIUM);
        assertThat(twoCol.linkColumns()).isEqualTo(2);

        long distinctX = oneCol.links().stream().map(TextCardRenderer.Link::x).distinct().count();
        assertThat(distinctX).isEqualTo(1);
        long twoColX = twoCol.links().stream().map(TextCardRenderer.Link::x).distinct().count();
        assertThat(twoColX).isEqualTo(2);
    }

    @Test
    void links_keep_their_number_and_label() {
        TextCardRenderer.Layout layout = TextCardRenderer.layout("Chest pain", BODY,
                List.of("Ask about radiation", "Start oxygen", "Order ECG", "Call the senior"),
                1024, TextScale.MEDIUM);

        assertThat(layout.links()).extracting(TextCardRenderer.Link::number)
                .containsExactly(1, 2, 3, 4);
        assertThat(layout.links()).extracting(TextCardRenderer.Link::label)
                .containsExactly("Ask about radiation", "Start oxygen", "Order ECG", "Call the senior");
    }

    @Test
    void scale_sets_the_starting_size_and_long_text_still_clamps() {
        TextCardRenderer.Layout small =
                TextCardRenderer.layout("Chest pain", BODY, List.of(), 1024, TextScale.SMALL);
        TextCardRenderer.Layout large =
                TextCardRenderer.layout("Chest pain", BODY, List.of(), 1024, TextScale.LARGE);
        assertThat(large.bodyPoints()).isGreaterThan(small.bodyPoints());

        String huge = "chest pain ".repeat(2000);
        TextCardRenderer.Layout clampedSmall =
                TextCardRenderer.layout("Chest pain", huge, List.of(), 1024, TextScale.SMALL);
        TextCardRenderer.Layout clampedLarge =
                TextCardRenderer.layout("Chest pain", huge, List.of(), 1024, TextScale.LARGE);
        assertThat(clampedSmall.bodyPoints()).isEqualTo(TextCardRenderer.MIN_BODY_POINTS);
        assertThat(clampedLarge.bodyPoints()).isEqualTo(TextCardRenderer.MIN_BODY_POINTS);
    }

    @Test
    void short_text_grows_to_use_the_frame_instead_of_sitting_at_the_preset() {
        TextCardRenderer.Layout layout = TextCardRenderer.layout(
                "Arrival", "Mr Bell, 58, is in terrible shape.", List.of("Begin"), 1024,
                TextScale.MEDIUM);

        assertThat(layout.bodyPoints()).isGreaterThan(TextScale.MEDIUM.basePoints());

        int top = layout.bodyLines().get(0).top();
        int bottom = layout.bodyLines().get(layout.bodyLines().size() - 1).bottom();
        assertThat(bottom - top).isGreaterThan(layout.height() * 6 / 10);
    }

    @Test
    void no_line_is_wider_than_the_text_column_at_any_grown_size() {
        TextCardRenderer.Layout layout = TextCardRenderer.layout(
                "Arrival", "Mr Bell, 58, is in terrible shape.", List.of("Begin"), 1024,
                TextScale.LARGE);

        for (TextCardRenderer.Line line : layout.bodyLines()) {
            assertThat(line.right() - line.left()).isLessThanOrEqualTo(layout.bodyWidth());
        }
    }

    @Test
    void a_list_item_whose_text_starts_with_a_space_keeps_its_number() {
        TextCardRenderer.Layout layout = TextCardRenderer.layout(
                "Arrival", "<ol><li>first item</li><li> second item</li></ol>",
                List.of(), 1024, TextScale.MEDIUM);

        assertThat(layout.bodyLines())
                .anySatisfy(line -> assertThat(line.text()).startsWith("2. second"));
    }

    @Test
    void png_bytes_encode_the_image() {
        BufferedImage image = TextCardRenderer.render("Chest pain", BODY, List.of(), 512, TextScale.MEDIUM);
        byte[] bytes = TextCardRenderer.png(image);
        assertThat(bytes).isNotEmpty();
        // PNG signature.
        assertThat(bytes[0] & 0xff).isEqualTo(0x89);
        assertThat(bytes[1] & 0xff).isEqualTo(0x50);
        assertThat(bytes[2] & 0xff).isEqualTo(0x4e);
        assertThat(bytes[3] & 0xff).isEqualTo(0x47);
    }
}
