package com.nosm.elearning.ariadne.render;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Renders a node's text as a static 4:3 PNG at publish time and reports the
 * static-store url the in-world controller loads.
 *
 * <p>One file per node per revision, at
 * {@code images/text/&lt;slug&gt;/&lt;nodeId&gt;-&lt;revision&gt;.png} under the
 * configured image root. Because the path is keyed by revision, publishing a
 * new revision never rewrites or repoints an earlier one: a render-setting
 * change only shows up on revisions published after it. {@link #url} answers
 * from the filesystem, so a restart does not lose the mapping and a node whose
 * revision was published with the mode off simply has no url.
 *
 * <p>{@link #disabled()} is the inert instance a store with no image root uses:
 * it writes nothing and serves nothing.
 */
public final class TextImageService {

    private static final String PREFIX = "images/text";
    private static final TextImageService DISABLED = new TextImageService(null);

    private final Path root;

    public TextImageService(Path root) {
        this.root = root;
    }

    /** An inert service: nothing is rendered, no url is ever reported. */
    public static TextImageService disabled() {
        return DISABLED;
    }

    /** One node to render: its id, title, (markup) text and option labels. */
    public record Card(int nodeId, String title, String markup, List<String> links) {
    }

    /**
     * Renders every card with non-blank text and returns how many were written.
     * A {@code mode} of {@code off} (or a disabled service) writes nothing.
     */
    public int publish(String slug, int revision, List<Card> cards, String mode,
                       int width, TextScale scale) {
        if (root == null || cards == null || isOff(mode)) {
            return 0;
        }
        int written = 0;
        for (Card card : cards) {
            if (card == null || card.markup() == null || card.markup().isBlank()) {
                continue;
            }
            Path file = root.resolve(relative(slug, card.nodeId(), revision));
            try {
                Files.createDirectories(file.getParent());
                Files.write(file, TextCardRenderer.png(
                        TextCardRenderer.render(card.title(), card.markup(),
                                card.links() == null ? List.of() : card.links(), width, scale)));
                written++;
            } catch (IOException e) {
                throw new UncheckedIOException(
                        "cannot write text image " + file, e);
            }
        }
        return written;
    }

    /**
     * The static-store url for a node's card, or an empty string when the file
     * is absent (never rendered, the mode was off, or this service is disabled).
     */
    public String url(String slug, int nodeId, int revision) {
        if (root == null) {
            return "";
        }
        String relative = relative(slug, nodeId, revision);
        return relative.isEmpty() ? "" : (Files.isRegularFile(root.resolve(relative)) ? relative : "");
    }

    private static String relative(String slug, int nodeId, int revision) {
        if (slug == null || slug.isBlank() || slug.indexOf('/') >= 0 || slug.indexOf('\\') >= 0
                || slug.contains("..")) {
            return "";
        }
        return PREFIX + "/" + slug + "/" + nodeId + "-" + revision + ".png";
    }

    private static boolean isOff(String mode) {
        return mode == null || mode.equalsIgnoreCase("off");
    }
}
