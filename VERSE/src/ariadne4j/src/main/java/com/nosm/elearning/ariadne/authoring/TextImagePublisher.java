package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.render.TextImageService;
import com.nosm.elearning.ariadne.render.TextScale;
import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws the text cards for a map's freshly published revision.
 *
 * <p>Publishing is the only moment a card is drawn, so the render settings in
 * force at that moment decide the result: a revision published with the image
 * mode {@code off} carries no images at all, and changing a render setting never
 * touches a revision that is already published. The cards come from the pinned
 * snapshot, so what is drawn is exactly what the revision serves.
 *
 * <p>{@link #disabled()} is the inert instance a configuration with no image
 * store uses: a controller that receives it publishes without rendering.
 */
public class TextImagePublisher {

    private final MapStore store;
    private final SettingsStore settings;
    private final TextImageService images;

    public TextImagePublisher(MapStore store, SettingsStore settings, TextImageService images) {
        this.store = store;
        this.settings = settings;
        this.images = images;
    }

    /** The inert publisher: no store, nothing rendered. */
    public static TextImagePublisher disabled() {
        return new TextImagePublisher(null, null, TextImageService.disabled());
    }

    /**
     * Renders one card per node of the snapshot pinned at {@code revision},
     * using the current settings. Renders exactly the nodes this revision
     * serves; a missing snapshot renders nothing rather than failing the
     * publish that just succeeded.
     */
    public void render(String slug, int revision) {
        if (store == null) {
            return;
        }
        InstanceSettings current = settings.load();
        store.published(slug, revision).ifPresent(snapshot -> images.publish(slug, revision,
                cards(snapshot),
                current.value("textImageMode"),
                current.intValue("textImageWidth", 1024),
                TextScale.of(current.value("textImageScale"))));
    }

    private static List<TextImageService.Card> cards(DraftMap snapshot) {
        List<TextImageService.Card> cards = new ArrayList<>();
        for (MapNode node : snapshot.nodes()) {
            cards.add(new TextImageService.Card(node.id(), node.title(), node.text(),
                    labels(snapshot.links(), node.id())));
        }
        return cards;
    }

    /** The labels a node offers, in order, with hidden links left out. */
    private static List<String> labels(List<MapLink> links, int nodeId) {
        List<MapLink> offered = new ArrayList<>();
        for (MapLink link : links) {
            if (link.fromNodeId() == nodeId && !link.hidden()) {
                offered.add(link);
            }
        }
        offered.sort(Comparator.comparingInt(MapLink::order));
        List<String> labels = new ArrayList<>();
        for (MapLink link : offered) {
            labels.add(link.label());
        }
        return labels;
    }
}
