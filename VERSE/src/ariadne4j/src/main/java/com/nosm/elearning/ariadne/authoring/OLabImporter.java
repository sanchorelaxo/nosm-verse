package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.databind.JsonNode;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Carries an existing OpenLabyrinth map into the authoring store as a fresh
 * draft. Two source shapes are understood: a JSON export in the OLab4 style and
 * a legacy labyrinth v3 XML file. Both parse into a {@link ParsedGraph} of
 * in-memory nodes and links whose source ids the importer then remaps 1..n and
 * hands to {@link MapStore} as a new map plus node and link inserts.
 *
 * <p>Import is a one-way door: it only ever mints a new DRAFT at revision 1
 * with no assets. It never reads or writes a published revision.
 *
 * <p><strong>Assumed OLab4 JSON field names (representative, not a verified
 * byte-for-byte export).</strong> The repo holds no real OLab4 export, so these
 * names are the ones the fixture uses and the importer reads:
 * a top-level {@code name} and {@code summary}; a {@code nodes} array whose
 * entries carry {@code id} (the source id), {@code title}, {@code text},
 * {@code type} ({@code start}/{@code middle}/{@code end}) and a {@code links}
 * array; each link carries {@code targetId} (the source id it points at, absent
 * for an open-ended option), {@code label} and {@code order}. Elements with no
 * authoring counterpart are collected from {@code questionBanks} and
 * {@code lightningRules}.
 *
 * <p><strong>Assumed labyrinth v3 element names (representative).</strong> The
 * root is a {@code <labyrinth>} element; the labyrinth's root node is the first
 * {@code <node>} child and becomes the start node. Each {@code <node>} carries
 * {@code id}, {@code title} and {@code type} attributes and a nested
 * {@code <text>} element; each nested {@code <link>} carries {@code target},
 * {@code label} and {@code order} attributes.
 */
public class OLabImporter {

    /** The largest node count an import accepts; beyond this the file is refused. */
    private static final int MAX_NODES = 2000;

    /** The author recorded against an imported map in slice 2 (roles are deferred). */
    private static final String IMPORT_AUTHOR = "import";

    /**
     * Parses an OLab4-style JSON export. The caller has already parsed the file
     * into a tree, so a JSON syntax error surfaces there, not here.
     */
    public ParsedGraph importJson(JsonNode export) {
        String name = text(export, "name", "Imported map");
        String summary = text(export, "summary", "");

        List<ParsedNode> nodes = new ArrayList<>();
        JsonNode nodeArray = export.get("nodes");
        if (nodeArray != null && nodeArray.isArray()) {
            for (JsonNode node : nodeArray) {
                int sourceId = node.path("id").asInt();
                String title = text(node, "title", "");
                String body = text(node, "text", "");
                NodeType type = nodeType(text(node, "type", "middle"));
                List<ParsedLink> links = new ArrayList<>();
                JsonNode linkArray = node.get("links");
                if (linkArray != null && linkArray.isArray()) {
                    for (JsonNode link : linkArray) {
                        Integer target = null;
                        if (link.hasNonNull("targetId")) {
                            target = link.get("targetId").asInt();
                        }
                        links.add(new ParsedLink(sourceId, target,
                                text(link, "label", ""), link.path("order").asInt()));
                    }
                }
                nodes.add(new ParsedNode(sourceId, title, body, type, links));
            }
        }
        enforceLimit(nodes.size());

        List<String> unsupported = new ArrayList<>();
        collectNamed(export.get("questionBanks"), "questionBank", unsupported);
        collectNamed(export.get("lightningRules"), "lightningRule", unsupported);

        return new ParsedGraph(name, summary, nodes, unsupported);
    }

    /** Parses a legacy labyrinth v3 XML file into the same intermediate shape. */
    public ParsedGraph importLegacyXml(String xml) {
        Document doc = parseXml(xml);
        Element root = doc.getDocumentElement();

        String name = attribute(root, "name", "Imported labyrinth");
        String summary = attribute(root, "summary", "");

        List<ParsedNode> nodes = new ArrayList<>();
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE || !"node".equals(child.getNodeName())) {
                continue;
            }
            Element node = (Element) child;
            int sourceId = parseInt(attribute(node, "id", "0"));
            String title = attribute(node, "title", "");
            NodeType type = nodeType(attribute(node, "type", "middle"));
            String body = childText(node, "text");

            List<ParsedLink> links = new ArrayList<>();
            NodeList linkEls = node.getElementsByTagName("link");
            for (int j = 0; j < linkEls.getLength(); j++) {
                Element link = (Element) linkEls.item(j);
                String targetAttr = link.getAttribute("target");
                Integer target = targetAttr == null || targetAttr.isEmpty()
                        ? null : parseInt(targetAttr);
                links.add(new ParsedLink(sourceId, target,
                        attribute(link, "label", ""), parseInt(attribute(link, "order", "0"))));
            }
            nodes.add(new ParsedNode(sourceId, title, body, type, links));
        }
        enforceLimit(nodes.size());
        return new ParsedGraph(name, summary, nodes, new ArrayList<>());
    }

    /**
     * Materializes a parsed graph as a new draft: creates the map, then its
     * nodes, then its links with every source id remapped to the fresh node id
     * the store minted, so a link that pointed at source node {@code s} points
     * at the new node whose source id was {@code s}. A dry run reports what
     * would be created and touches nothing; a duplicate slug is left to
     * {@link MapStore#createMap}, which refuses it with a 409.
     *
     * <p>The whole graph is validated in memory before the first store write, so
     * a link the store would reject (an empty label, an END-node source, a
     * self-link) leaves nothing behind: the request fails with a 422 and no
     * half-built map. A declared target that does not resolve to an imported
     * node is reported as unsupported and its link is skipped, rather than being
     * silently materialized as an open (targetless) link; a genuinely targetless
     * declared link still imports as an open link.
     */
    public ImportReport materialize(MapStore store, ParsedGraph graph, boolean dryRun) {
        String slug = Slug.of(graph.name());
        List<ParsedNode> nodes = graph.nodes();
        Integer startSource = startSourceId(nodes);

        Set<Integer> sourceIds = new HashSet<>();
        Map<Integer, NodeType> typeBySource = new LinkedHashMap<>();
        for (ParsedNode node : nodes) {
            sourceIds.add(node.sourceId());
            boolean isStart = startSource != null && startSource == node.sourceId();
            typeBySource.put(node.sourceId(), isStart ? NodeType.START : node.type());
        }

        List<String> unsupported = new ArrayList<>(graph.unsupported());
        List<ParsedLink> linksToCreate = new ArrayList<>();
        for (ParsedNode node : nodes) {
            NodeType fromType = typeBySource.get(node.sourceId());
            for (ParsedLink link : node.links()) {
                if (link.label() == null || link.label().isEmpty()) {
                    throw AuthoringException.unprocessable("the link label is required");
                }
                if (link.label().length() > 60) {
                    throw AuthoringException.unprocessable("the label may not exceed 60 characters");
                }
                if (fromType == NodeType.END) {
                    throw AuthoringException.unprocessable("an end node has no options");
                }
                Integer to = link.toSourceId();
                if (to != null) {
                    if (to.equals(node.sourceId())) {
                        throw AuthoringException.unprocessable("a link cannot point at its own node");
                    }
                    if (!sourceIds.contains(to)) {
                        unsupported.add("link: " + link.label() + " from node " + node.sourceId()
                                + " targets node " + to + ", which is not in the file");
                        continue;
                    }
                }
                linksToCreate.add(link);
            }
        }

        if (dryRun) {
            return new ImportReport(slug, nodes.size(), linksToCreate.size(), unsupported);
        }

        store.createMap(graph.name(), graph.summary(), IMPORT_AUTHOR);

        Map<Integer, Integer> idBySource = new LinkedHashMap<>();
        for (ParsedNode node : nodes) {
            NodeType type = typeBySource.get(node.sourceId());
            MapNode created = store.createNode(slug, node.title(), node.text(), type, 0, 0);
            idBySource.put(node.sourceId(), created.id());
        }
        if (startSource != null) {
            store.setStartNode(slug, idBySource.get(startSource));
        }

        for (ParsedLink link : linksToCreate) {
            Integer from = idBySource.get(link.fromSourceId());
            Integer to = link.toSourceId() == null ? null : idBySource.get(link.toSourceId());
            store.addLink(slug, from, to, link.label());
        }
        return new ImportReport(slug, nodes.size(), linksToCreate.size(), unsupported);
    }

    /** The source id that becomes the start node: the first typed start, else the first node. */
    private Integer startSourceId(List<ParsedNode> nodes) {
        for (ParsedNode node : nodes) {
            if (node.type() == NodeType.START) {
                return node.sourceId();
            }
        }
        return nodes.isEmpty() ? null : nodes.get(0).sourceId();
    }

    private void enforceLimit(int nodeCount) {
        if (nodeCount > MAX_NODES) {
            throw AuthoringException.unprocessable("the map has more than " + MAX_NODES + " nodes");
        }
    }

    private void collectNamed(JsonNode array, String kind, List<String> unsupported) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode element : array) {
            String label = element.path("name").asText("");
            unsupported.add(kind + ": " + label);
        }
    }

    private Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (SAXParseException e) {
            throw AuthoringException.unprocessable("the file is not valid XML at line "
                    + e.getLineNumber() + " and column " + e.getColumnNumber());
        } catch (Exception e) {
            throw AuthoringException.unprocessable("the file is not a valid labyrinth: " + e.getMessage());
        }
    }

    private NodeType nodeType(String raw) {
        if (raw == null) {
            return NodeType.MIDDLE;
        }
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "start" -> NodeType.START;
            case "end" -> NodeType.END;
            default -> NodeType.MIDDLE;
        };
    }

    private String text(JsonNode node, String field, String fallback) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? fallback : value.asText();
    }

    private String childText(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        return list.getLength() == 0 ? "" : list.item(0).getTextContent().trim();
    }

    private String attribute(Element element, String name, String fallback) {
        String value = element.getAttribute(name);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private int parseInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * A parsed source graph before ids are remapped: the map identity plus every
     * node (each carrying its own links) and the elements that had no authoring
     * counterpart.
     */
    public record ParsedGraph(String name, String summary, List<ParsedNode> nodes,
                              List<String> unsupported) {
    }

    /** One source node and its outgoing links, keyed by the source's own id. */
    public record ParsedNode(int sourceId, String title, String text, NodeType type,
                             List<ParsedLink> links) {
    }

    /** One source link: the source node id, the target source id (null when open) and its label. */
    public record ParsedLink(int fromSourceId, Integer toSourceId, String label, int order) {
    }
}
