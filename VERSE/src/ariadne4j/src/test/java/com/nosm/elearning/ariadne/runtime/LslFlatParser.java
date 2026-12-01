package com.nosm.elearning.ariadne.runtime;

import java.util.ArrayList;
import java.util.List;

/**
 * Test-scope mirror of the in-world parser. Mirrors controller.lsl:352-495 exactly:
 * flat chunking on " />, />, <, >, newline, element = text before the first space,
 * attributes = name="value" pairs, assets read as <asset> blocks with child elements.
 */
final class LslFlatParser {

    record Result(String nodeId, String sessionId, List<String> linkLabels,
                  List<String> linkRefs, List<AriadneAsset> assets, String plainText) {}

    static Result parse(String body) {
        List<String> labels = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        String nodeId = "";
        String sessionId = "";

        for (String line : body.split("\"/>|/>|<|>|\n", -1)) {
            int space = line.indexOf(' ');
            String element = space < 0 ? "" : line.substring(0, space);
            if (space < 0) {
                continue;
            }
            String[] parts = line.substring(space + 1).split("=\"|\" ", -1);
            for (int i = 0; i + 1 < parts.length; i += 2) {
                String name = parts[i];
                String value = parts[i + 1];
                if (element.equals("link")) {
                    if (name.equals("label")) labels.add(value);
                    if (name.equals("ref")) refs.add(value);
                } else if (element.equals("node")) {
                    if (name.equals("id")) nodeId = value;
                } else if (element.equals("session")) {
                    if (name.equals("id")) sessionId = value;
                }
            }
        }
        return new Result(nodeId, sessionId, labels, refs, parseAssets(body),
                elementText(body, "contentText"));
    }

    /** The tag-stripped projection the in-world text page prints. */
    private static String elementText(String body, String tag) {
        int start = body.indexOf("<" + tag + ">");
        if (start < 0) {
            return "";
        }
        start += tag.length() + 2;
        int end = body.indexOf("</" + tag + ">", start);
        return end < 0 ? "" : body.substring(start, end).trim();
    }

    private static List<AriadneAsset> parseAssets(String body) {
        List<AriadneAsset> out = new ArrayList<>();
        int pos = body.indexOf("<asset>");
        while (pos != -1) {
            String rest = body.substring(pos + 7);
            int end = rest.indexOf("</asset>");
            if (end == -1) {
                break;
            }
            String block = rest.substring(0, end);
            out.add(new AriadneAsset(
                Integer.parseInt(child(block, "id")),
                child(block, "type"),
                child(block, "name"),
                child(block, "value"),
                child(block, "target"),
                "true".equals(child(block, "displace"))));
            pos = body.indexOf("<asset>", pos + 7 + end);
        }
        return out;
    }

    private static String child(String block, String tag) {
        int start = block.indexOf("<" + tag + ">") + tag.length() + 2;
        int end = block.indexOf("</" + tag + ">");
        return start < tag.length() + 2 || end < 0 ? "" : block.substring(start, end);
    }
}
