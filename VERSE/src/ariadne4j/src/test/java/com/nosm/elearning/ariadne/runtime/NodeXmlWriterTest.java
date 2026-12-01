package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import org.xml.sax.InputSource;
import static org.assertj.core.api.Assertions.assertThat;

class NodeXmlWriterTest {

    private final NodeXmlWriter writer = new NodeXmlWriter();

    private static NodeView chestPainNode(String content) {
        return new NodeView(12, "Chest pain", "Mr Bell", content, false,
            List.of(new OptionLink(57, 13, "Ask about radiation"),
                    new OptionLink(58, 14, "Start oxygen"),
                    new OptionLink(61, 15, "Order ECG")),
            List.of(new AriadneAsset(1, "SLAnimation", "clutch_chest",
                    "http://example.org/sl/chest.bvh", "a1b2c3d4", false)));
    }

    private static Document parse(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    @Test
    void root_carries_the_node_id_label_and_terminal_flag() throws Exception {
        Element root = parse(writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9))
                .getDocumentElement();
        assertThat(root.getTagName()).isEqualTo("node");
        assertThat(root.getAttribute("id")).isEqualTo("12");
        assertThat(root.getAttribute("label")).isEqualTo("Chest pain");
        assertThat(root.getAttribute("terminal")).isEqualTo("false");
    }

    /**
     * The in-world text page prints what the controller sends it, so sending
     * markup shows literal tags on the prim. The contract therefore also carries
     * the tag-stripped projection, escaped normally for XML text.
     */
    @Test
    void a_plain_text_projection_accompanies_the_markup() throws Exception {
        Document doc = parse(writer.toXml(chestPainNode("BP < 90 &amp; <b>pale</b>"), "9f2c41", 9));

        NodeList plain = doc.getElementsByTagName("contentText");
        assertThat(plain.getLength()).isEqualTo(1);
        assertThat(plain.item(0).getTextContent()).isEqualTo("BP < 90 & pale");
        assertThat(plain.item(0).getPreviousSibling()).isNotNull();
        assertThat(doc.getElementsByTagName("content").item(0).getTextContent())
                .isEqualTo("BP < 90 &amp; <b>pale</b>");
    }

    @Test
    void links_declare_count_max_and_one_entry_per_link_in_ascending_number() throws Exception {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        Element links = (Element) parse(xml).getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("3");
        assertThat(links.getAttribute("max")).isEqualTo("9");

        NodeList link = links.getElementsByTagName("link");
        assertThat(link.getLength()).isEqualTo(3);
        for (int i = 0; i < 3; i++) {
            assertThat(((Element) link.item(i)).getAttribute("number")).isEqualTo(String.valueOf(i + 1));
        }
        Element second = (Element) link.item(1);
        assertThat(second.getAttribute("id")).isEqualTo("58");
        assertThat(second.getAttribute("ref")).isEqualTo("14");
        assertThat(second.getAttribute("label")).isEqualTo("Start oxygen");
    }

    @Test
    void the_last_attribute_is_followed_by_a_space_before_the_self_closing_slash() {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        assertThat(xml).contains("label=\"Order ECG\" />");
    }

    @Test
    void session_is_echoed_as_element_and_as_legacy_sessionid() throws Exception {
        String xml = writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9);
        Document doc = parse(xml);
        Element session = (Element) doc.getElementsByTagName("session").item(0);
        assertThat(session.getAttribute("id")).isEqualTo("9f2c41");
        assertThat(session.getAttribute("type")).isEqualTo("OL");
        assertThat(doc.getElementsByTagName("sessionId").item(0).getTextContent()).isEqualTo("9f2c41");
    }

    @Test
    void assets_are_blocks_with_child_elements_in_authoring_order() throws Exception {
        Document doc = parse(writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9));
        Element asset = (Element) doc.getElementsByTagName("asset").item(0);
        assertThat(asset.getElementsByTagName("id").item(0).getTextContent()).isEqualTo("1");
        assertThat(asset.getElementsByTagName("type").item(0).getTextContent()).isEqualTo("SLAnimation");
        assertThat(asset.getElementsByTagName("name").item(0).getTextContent()).isEqualTo("clutch_chest");
        assertThat(asset.getElementsByTagName("value").item(0).getTextContent())
                .isEqualTo("http://example.org/sl/chest.bvh");
        assertThat(asset.getElementsByTagName("target").item(0).getTextContent()).isEqualTo("a1b2c3d4");
        assertThat(asset.getElementsByTagName("displace").item(0).getTextContent()).isEqualTo("false");
    }

    @Test
    void special_characters_are_escaped_once_and_parsed_back_unchanged() throws Exception {
        String content = "BP < 90 & falling \"fast\" it's bad";
        String xml = writer.toXml(chestPainNode(content), "9f2c41", 9);
        assertThat(xml).contains("&lt;").contains("&amp;");
        assertThat(parse(xml).getElementsByTagName("content").item(0).getTextContent())
                .isEqualTo(content);
    }

    @Test
    void an_end_node_has_count_zero_and_no_link_children() throws Exception {
        NodeView end = new NodeView(28, "Outcome", "Outcome", "The patient stabilises.", true,
                List.of(), List.of());
        Document doc = parse(writer.toXml(end, "9f2c41", 9));
        assertThat(doc.getDocumentElement().getAttribute("terminal")).isEqualTo("true");
        Element links = (Element) doc.getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("0");
        assertThat(links.getElementsByTagName("link").getLength()).isZero();
    }

    @Test
    void removing_a_link_renumbers_the_rest_without_a_gap() throws Exception {
        NodeView filtered = new NodeView(12, "Chest pain", "Mr Bell", "x", false,
                List.of(new OptionLink(58, 14, "Start oxygen"),
                        new OptionLink(61, 15, "Order ECG")),
                List.of());
        Element links = (Element) parse(writer.toXml(filtered, "9f2c41", 9))
                .getElementsByTagName("links").item(0);
        assertThat(links.getAttribute("count")).isEqualTo("2");
        assertThat(((Element) links.getElementsByTagName("link").item(0)).getAttribute("number")).isEqualTo("1");
        assertThat(((Element) links.getElementsByTagName("link").item(1)).getAttribute("number")).isEqualTo("2");
        assertThat(((Element) links.getElementsByTagName("link").item(1)).getAttribute("id")).isEqualTo("61");
    }

    @Test
    void a_text_image_is_emitted_between_content_and_links_with_src_and_seconds() throws Exception {
        NodeView withImage = new NodeView(12, "Chest pain", "Mr Bell", "Mr Bell is pale.", false,
                List.of(new OptionLink(57, 13, "Ask about radiation")), List.of(), List.of(),
                "images/text/chest-pain-101/12-3.png");
        Document doc = parse(writer.toXml(withImage, "9f2c41", 9,
                new TextImage("images/text/chest-pain-101/12-3.png", 6)));

        Element image = (Element) doc.getElementsByTagName("textImage").item(0);
        assertThat(image.getAttribute("src")).isEqualTo("images/text/chest-pain-101/12-3.png");
        assertThat(image.getAttribute("seconds")).isEqualTo("6");
        assertThat(doc.getElementsByTagName("content").item(0).getTextContent())
                .isEqualTo("Mr Bell is pale.");
        assertThat(childTags(doc)).containsSubsequence("content", "textImage", "links");
    }

    @Test
    void no_textImage_element_is_emitted_without_an_image() throws Exception {
        Document doc = parse(writer.toXml(chestPainNode("Mr Bell is pale."), "9f2c41", 9,
                TextImage.none()));
        assertThat(doc.getElementsByTagName("textImage").getLength()).isZero();
    }

    private static List<String> childTags(Document doc) {
        NodeList children = doc.getDocumentElement().getChildNodes();
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i).getNodeType() == org.w3c.dom.Node.ELEMENT_NODE) {
                tags.add(children.item(i).getNodeName());
            }
        }
        return tags;
    }

    @Test
    void an_error_document_uses_the_error_root_and_a_code() throws Exception {
        Element root = parse(NodeXmlWriter.error(404, "node not found")).getDocumentElement();
        assertThat(root.getTagName()).isEqualTo("error");
        assertThat(root.getAttribute("code")).isEqualTo("404");
        assertThat(root.getTextContent()).isEqualTo("node not found");
    }
}
