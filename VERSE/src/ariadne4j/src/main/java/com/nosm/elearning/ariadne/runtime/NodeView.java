package com.nosm.elearning.ariadne.runtime;

import java.util.List;

/**
 * One node as the runtime serves it: the text the player sees, the options
 * numbered 1..n, the assets in order, and the visible counters that ride on the
 * page. A session-aware read fills {@code counters} from the per-session state;
 * a read with no session (the legacy port alone) leaves them at their start
 * values.
 *
 * <p>The seven-argument constructor keeps the slice-1 shape working: it defaults
 * {@code counters} to an empty list, so no slice-1 call site changes.
 */
public record NodeView(int nodeId, String label, String title, String content,
                       boolean terminal, List<OptionLink> links, List<AriadneAsset> assets,
                       List<CounterView> counters) {

    public NodeView(int nodeId, String label, String title, String content,
                    boolean terminal, List<OptionLink> links, List<AriadneAsset> assets) {
        this(nodeId, label, title, content, terminal, links, assets, List.of());
    }
}
