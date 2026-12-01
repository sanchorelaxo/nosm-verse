package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The map validator: one pass over an immutable {@link DraftMap} that collects
 * every fault, never the first it meets. It is a Spring component only so the
 * live {@code maxOptions} and {@code textImageMode} arrive from the
 * {@link SettingsStore}; the work itself is a pure walk of the graph.
 *
 * <p>Reachability is a breadth-first walk from the start node following the
 * visible links, so a hidden option does not carry the player anywhere.
 * Unreachable nodes and dead ends are traversal faults, so a node that cannot be
 * reached at all is named once as unreachable and is not also called a dead end;
 * the content faults (too many options, a text over budget, a link order gap, a
 * missing target) are reported wherever they sit. The text budget is only
 * enforced when the image mode is {@code off}, because an image-rendered page is
 * not bounded by the 67 escaped character contract.
 */
@Component
public class MapValidator {

    private static final String TEXT_IMAGE_MODE = "textImageMode";
    private static final String MAX_OPTIONS = "maxOptions";
    private static final int DEFAULT_MAX_OPTIONS = 9;

    private final SettingsStore settings;

    public MapValidator(SettingsStore settings) {
        this.settings = settings;
    }

    /**
     * Every fault in {@code draft}, in a stable order: the missing start first,
     * then the per-node faults in node order, then the per-link faults. An empty
     * list means the map may be published.
     */
    public List<ValidationError> validate(DraftMap draft) {
        List<ValidationError> errors = new ArrayList<>();
        InstanceSettings live = settings.load();
        int maxOptions = live.intValue(MAX_OPTIONS, DEFAULT_MAX_OPTIONS);
        boolean imagesOff = "off".equals(live.value(TEXT_IMAGE_MODE));

        Map<Integer, MapNode> byId = new LinkedHashMap<>();
        for (MapNode n : draft.nodes()) {
            byId.put(n.id(), n);
        }
        Map<Integer, List<MapLink>> outgoing = new LinkedHashMap<>();
        for (MapLink l : draft.links()) {
            outgoing.computeIfAbsent(l.fromNodeId(), k -> new ArrayList<>()).add(l);
        }

        Integer start = draft.map().startNodeId();
        Set<Integer> reachable = new HashSet<>();
        if (start == null) {
            errors.add(new ValidationError("no-start-node", null,
                    "the map has no start node"));
        } else {
            reachable = reachableFrom(start, byId, outgoing);
            for (MapNode n : draft.nodes()) {
                if (!reachable.contains(n.id())) {
                    errors.add(new ValidationError("unreachable-node", n.id(),
                            "node " + n.id() + " is not reachable from the start"));
                }
            }
        }

        for (MapNode n : draft.nodes()) {
            List<MapLink> visible = visibleLinks(outgoing.getOrDefault(n.id(), List.of()));
            if (reachable.contains(n.id()) && n.type() != NodeType.END && visible.isEmpty()) {
                errors.add(new ValidationError("dead-end-node", n.id(),
                        "node " + n.id() + " has no outgoing link"));
            }
            if (visible.size() > maxOptions) {
                errors.add(new ValidationError("too-many-options", n.id(),
                        "node " + n.id() + " holds " + visible.size()
                                + " options, more than " + maxOptions));
            }
            for (int i = 0; i < visible.size(); i++) {
                if (visible.get(i).order() != i + 1) {
                    errors.add(new ValidationError("link-order-gap", n.id(),
                            "the visible order of node " + n.id() + " is not contiguous"));
                }
            }
            if (TextBudget.overLimit(n.text())) {
                errors.add(new ValidationError("text-over-limit", n.id(),
                        "the text of node " + n.id() + " is too long"));
            }
            if (imagesOff && !TextBudget.fits67(n.text())) {
                errors.add(new ValidationError("text-too-long", n.id(),
                        "the text of node " + n.id()
                                + " exceeds the 67 character media page budget"));
            }
        }

        for (MapLink l : draft.links()) {
            if (l.hidden()) {
                continue;
            }
            Integer to = l.toNodeId();
            // A null target is an open link, not a fault; only a non-null target
            // that is not in the map is a missing target.
            if (to != null && !byId.containsKey(to)) {
                errors.add(new ValidationError("missing-target", l.fromNodeId(),
                        "a link from node " + l.fromNodeId()
                                + " targets a node not in the map"));
            }
        }
        return errors;
    }

    /** The nodes reachable from {@code start} by following the visible links, breadth-first. */
    private Set<Integer> reachableFrom(Integer start, Map<Integer, MapNode> byId,
                                       Map<Integer, List<MapLink>> outgoing) {
        Set<Integer> seen = new HashSet<>();
        if (!byId.containsKey(start)) {
            return seen;
        }
        Deque<Integer> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            int current = queue.poll();
            for (MapLink l : outgoing.getOrDefault(current, List.of())) {
                Integer to = l.toNodeId();
                if (!l.hidden() && to != null && byId.containsKey(to) && seen.add(to)) {
                    queue.add(to);
                }
            }
        }
        return seen;
    }

    /** The node's offered links in authoring order: the ones the render numbers 1..n. */
    private List<MapLink> visibleLinks(List<MapLink> links) {
        List<MapLink> visible = new ArrayList<>();
        for (MapLink l : links) {
            if (!l.hidden()) {
                visible.add(l);
            }
        }
        visible.sort(Comparator.comparingInt(MapLink::order));
        return visible;
    }
}
