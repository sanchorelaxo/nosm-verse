package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LslContractTest {

    private final NodeXmlWriter writer = new NodeXmlWriter();

    private static NodeView chestPain(String content) {
        return new NodeView(12, "Chest pain", "Mr Bell", content, false,
            List.of(new OptionLink(57, 13, "Ask about radiation"),
                    new OptionLink(58, 14, "Start oxygen"),
                    new OptionLink(61, 15, "Order ECG")),
            List.of(new AriadneAsset(1, "SLAnimation", "clutch_chest",
                    "http://example.org/sl/chest.bvh", "a1b2c3d4", false)));
    }

    @Test
    void the_in_world_parser_recovers_three_labels_and_three_refs() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("Mr Bell is pale."), "9f2c41", 9));

        assertThat(result.linkLabels())
            .containsExactly("Ask about radiation", "Start oxygen", "Order ECG");
        assertThat(result.linkRefs()).containsExactly("13", "14", "15");
        assertThat(result.nodeId()).isEqualTo("12");
        assertThat(result.sessionId()).isEqualTo("9f2c41");
    }

    @Test
    void the_in_world_asset_block_parser_recovers_all_six_fields() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("Mr Bell is pale."), "9f2c41", 9));

        assertThat(result.assets()).containsExactly(
            new AriadneAsset(1, "SLAnimation", "clutch_chest",
                "http://example.org/sl/chest.bvh", "a1b2c3d4", false));
    }

    @Test
    void a_scene_asset_displace_flag_survives_the_xml_round_trip() {
        NodeView scene = new NodeView(40, "Scene node", "Scene node", "Swap.", false,
            List.of(),
            List.of(new AriadneAsset(7, "Scene", "lobby", "lobby.oar", "", true)));
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(scene, "9f2c41", 9));

        assertThat(result.assets()).containsExactly(
            new AriadneAsset(7, "Scene", "lobby", "lobby.oar", "", true));
    }

    @Test
    void markup_in_the_content_does_not_become_a_phantom_link() {
        LslFlatParser.Result result =
            LslFlatParser.parse(writer.toXml(chestPain("BP < 90 & link label=\"x\""), "9f2c41", 9));

        assertThat(result.linkLabels()).hasSize(3);
        assertThat(result.linkLabels()).doesNotContain("x");
        assertThat(result.linkRefs()).hasSize(3);
    }

    @Test
    void the_parser_recovers_the_plain_text_projection_the_page_prints() {
        LslFlatParser.Result result = LslFlatParser.parse(
            writer.toXml(chestPain("Mr Bell is <b>pale</b> and sweating."), "9f2c41", 9));

        assertThat(result.plainText()).isEqualTo("Mr Bell is pale and sweating.");
    }

    @Test
    void an_end_node_yields_no_links_for_the_parser() {
        NodeView end = new NodeView(28, "Outcome", "Outcome", "Done.", true, List.of(), List.of());
        LslFlatParser.Result result = LslFlatParser.parse(writer.toXml(end, "9f2c41", 9));

        assertThat(result.linkLabels()).isEmpty();
        assertThat(result.linkRefs()).isEmpty();
    }
}
