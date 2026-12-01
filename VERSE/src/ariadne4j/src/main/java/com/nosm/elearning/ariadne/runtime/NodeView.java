package com.nosm.elearning.ariadne.runtime;

import java.util.List;

/**
 * One node as the runtime serves it: the text the player sees, the options
 * numbered 1..n, the assets in order, the visible counters that ride on the
 * page, and the url of the rendered text image when the published revision
 * carries one.
 *
 * <p>A session-aware read fills {@code counters} from the per-session state; a
 * read with no session (the legacy port alone) leaves them at their start
 * values. {@code textImageUrl} is the static-store path of the rendered card
 * for this node at its published revision, or {@code null} when the image mode
 * was off at publish time.
 *
 * <p>The shorter constructors keep the slice-1 and slice-4 shapes working:
 * they default the later components, so no earlier call site changes.
 */
public record NodeView(int nodeId, String label, String title, String content,
                       boolean terminal, List<OptionLink> links, List<AriadneAsset> assets,
                       List<CounterView> counters, String textImageUrl) {

    public NodeView(int nodeId, String label, String title, String content,
                    boolean terminal, List<OptionLink> links, List<AriadneAsset> assets,
                    List<CounterView> counters) {
        this(nodeId, label, title, content, terminal, links, assets, counters, null);
    }

    public NodeView(int nodeId, String label, String title, String content,
                    boolean terminal, List<OptionLink> links, List<AriadneAsset> assets) {
        this(nodeId, label, title, content, terminal, links, assets, List.of(), null);
    }
}
