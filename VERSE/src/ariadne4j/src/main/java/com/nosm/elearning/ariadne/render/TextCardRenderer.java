package com.nosm.elearning.ariadne.render;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a node into a static 4:3 PNG "text card". The card shows the node
 * title, its (styled) body text fitted to fill the card without horizontal
 * overflow, and its option links in one or two columns.
 *
 * <p>The public surface splits into {@link #layout(String, String, List, int,
 * TextScale)} (pure geometry, testable) and {@link #render(String, String,
 * List, int, TextScale)} (paints the image). Markup is sanitized and parsed by
 * {@link RichText} before it reaches the draw path, so nothing here executes
 * user input; it only measures and draws the already-whitelisted runs.
 */
public final class TextCardRenderer {

    public static final int MIN_BODY_POINTS = 8;

    private static final String FAMILY = Font.SANS_SERIF;
    private static final float LINE_HEIGHT_FACTOR = 1.4f;
    private static final float TITLE_SCALE_FACTOR = 1.4f;

    private static final Color BACKGROUND = new Color(0xFFFFFF);
    private static final Color TITLE_COLOR = new Color(0x1A1A1A);
    private static final Color BODY_COLOR = new Color(0x222222);
    private static final Color LINK_COLOR = new Color(0x0B5BD3);

    private TextCardRenderer() {
    }

    /** A styled body run with its glyphs positioned absolutely on the card. */
    private record Segment(String text, Font font, Color color, boolean underline,
                           int x, int baselineY) {
    }

    /** A body line: its segments plus the bounding box used for fit checks. */
    private record BodyLine(List<Segment> segments, int left, int top, int right, int bottom) {
    }

    /** Everything needed to paint one card. */
    private record Draw(int width, int height, int padding, String title, int titlePoints,
                        int titleBaselineY, int bodyPoints, int bodyAscent, int bodyDescent,
                        List<BodyLine> bodyLines, int linkColumns, int linkPoints, int linkAscent,
                        List<Link> links) {
    }

    /** Public geometry result the tests assert against. */
    public record Line(int left, int top, int right, int bottom, String text) {
    }

    /** A positioned, numbered option link. */
    public record Link(int number, String label, int x, int y, int column) {
    }

    /** The card geometry: dimensions, fitted size, wrapped lines and links. */
    public record Layout(int width, int height, int bodyPoints, int bodyWidth, int linkColumns,
                         List<Line> bodyLines, List<Link> links) {
    }

    public static Layout layout(String title, String markup, List<String> links,
                                int width, TextScale scale) {
        Draw d = compute(title, markup, links, width, scale);
        List<Line> lines = new ArrayList<>();
        for (BodyLine l : d.bodyLines()) {
            StringBuilder text = new StringBuilder();
            for (Segment seg : l.segments()) {
                text.append(seg.text());
            }
            lines.add(new Line(l.left(), l.top(), l.right(), l.bottom(), text.toString()));
        }
        return new Layout(d.width(), d.height(), d.bodyPoints(),
                d.width() - 2 * d.padding(), d.linkColumns(), lines, d.links());
    }

    public static BufferedImage render(String title, String markup, List<String> links,
                                       int width, TextScale scale) {
        Draw d = compute(title, markup, links, width, scale);
        BufferedImage image = new BufferedImage(d.width(), d.height(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(BACKGROUND);
            g.fillRect(0, 0, d.width(), d.height());

            if (d.title() != null && !d.title().isBlank()) {
                Font font = new Font(FAMILY, Font.BOLD, d.titlePoints());
                String clip = fitToWidth(g, font, d.title(), d.width() - 2 * d.padding());
                g.setFont(font);
                g.setColor(TITLE_COLOR);
                g.drawString(clip, d.padding(), d.titleBaselineY());
            }

            for (BodyLine line : d.bodyLines()) {
                for (Segment s : line.segments()) {
                    g.setFont(s.font());
                    g.setColor(s.color());
                    g.drawString(s.text(), s.x(), s.baselineY());
                    if (s.underline()) {
                        int w = g.getFontMetrics(s.font()).stringWidth(s.text());
                        g.setStroke(new BasicStroke(Math.max(1, s.font().getSize() / 12f)));
                        g.drawLine(s.x(), s.baselineY() + 1, s.x() + w, s.baselineY() + 1);
                    }
                }
            }

            if (!d.links().isEmpty()) {
                for (Link link : d.links()) {
                    Font font = new Font(FAMILY, Font.BOLD, d.linkPoints());
                    g.setFont(font);
                    g.setColor(LINK_COLOR);
                    g.drawString(link.number() + ". " + link.label(), link.x(),
                            link.y() + d.linkAscent());
                }
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    public static byte[] png(BufferedImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static Draw compute(String title, String markup, List<String> links,
                                int width, TextScale scale) {
        int height = width * 3 / 4;
        int padding = Math.max(8, width / 32);
        int bodyWidth = width - 2 * padding;

        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = probe.createGraphics();
        try {
            int titlePoints = Math.round(scale.basePoints() * TITLE_SCALE_FACTOR);
            Font titleFont = new Font(FAMILY, Font.BOLD, titlePoints);
            int titleAscent = g.getFontMetrics(titleFont).getAscent();
            int titleBaselineY = padding + titleAscent;
            int titleBand = titlePoints * 2 + 4;
            int bodyTop = (title == null || title.isBlank()) ? padding + 4 : titleBand;

            List<String> safeLinks = links == null ? List.of() : links;
            int linkCount = safeLinks.size();
            int linkColumns = linkCount <= 3 ? 1 : 2;
            int linkRows = linkCount == 0 ? 0 : (int) Math.ceil(linkCount / (double) linkColumns);
            int linkPoints = Math.max(MIN_BODY_POINTS,
                    Math.round(scale.basePoints() * 0.9f));
            int linkAscent = g.getFontMetrics(
                    new Font(FAMILY, Font.BOLD, linkPoints)).getAscent();
            int linkRowHeight = Math.round(linkPoints * LINE_HEIGHT_FACTOR);
            int linkBlockHeight = linkRows * linkRowHeight;
            int linkBlockTop = height - padding - linkBlockHeight;
            int bodyBottomLimit = linkBlockTop - 8;
            int availableBodyHeight = Math.max(MIN_BODY_POINTS, bodyBottomLimit - bodyTop);

            List<Inline> runs = RichText.parse(markup);

            // Grow towards the preset's fill target first, so a short body uses the
            // frame instead of sitting at the preset size; then shrink to the hard
            // limit, so a long body still fits the card.
            int targetHeight = Math.max(MIN_BODY_POINTS * 2,
                    Math.round(availableBodyHeight * scale.fillTarget()));
            int ceiling = Math.min(
                    Math.max(scale.basePoints(), Math.round(targetHeight / (LINE_HEIGHT_FACTOR * 2))),
                    Math.max(scale.basePoints(), widestWordPoints(runs, bodyWidth, g)));

            int bodyPoints = scale.basePoints();
            List<BodyLine> chosen = null;
            for (int pts = ceiling; pts >= MIN_BODY_POINTS; pts--) {
                List<BodyLine> candidate = placeBody(runs, pts, padding, bodyWidth, bodyTop, g);
                if (candidate.size() * Math.round(pts * LINE_HEIGHT_FACTOR) <= targetHeight) {
                    bodyPoints = pts;
                    chosen = candidate;
                    break;
                }
            }
            if (chosen == null) {
                for (int pts = scale.basePoints(); pts >= MIN_BODY_POINTS; pts--) {
                    List<BodyLine> candidate = placeBody(runs, pts, padding, bodyWidth, bodyTop, g);
                    if (candidate.size() * Math.round(pts * LINE_HEIGHT_FACTOR) <= availableBodyHeight) {
                        bodyPoints = pts;
                        chosen = candidate;
                        break;
                    }
                }
            }
            if (chosen == null) {
                bodyPoints = MIN_BODY_POINTS;
                chosen = placeBody(runs, MIN_BODY_POINTS, padding, bodyWidth, bodyTop, g);
            }

            FontMetrics bodyMetrics = g.getFontMetrics(new Font(FAMILY, Font.PLAIN, bodyPoints));
            int bodyAscent = bodyMetrics.getAscent();
            int bodyDescent = bodyMetrics.getDescent();

            List<Link> placed = new ArrayList<>();
            if (linkCount > 0) {
                int colWidth = bodyWidth / linkColumns;
                for (int i = 0; i < linkCount; i++) {
                    int column = i % linkColumns;
                    int row = i / linkColumns;
                    int x = padding + column * colWidth;
                    int y = linkBlockTop + row * linkRowHeight;
                    placed.add(new Link(i + 1, safeLinks.get(i), x, y, column + 1));
                }
            }

            return new Draw(width, height, padding, title, titlePoints, titleBaselineY,
                    bodyPoints, bodyAscent, bodyDescent, chosen, linkColumns, linkPoints,
                    linkAscent, placed);
        } finally {
            g.dispose();
        }
    }

    /** Wraps and positions the styled runs into lines falling below {@code bodyTop}. */
    private static List<BodyLine> placeBody(List<Inline> runs, int pts, int padding,
                                            int bodyWidth, int bodyTop, Graphics2D g) {
        int lineHeight = Math.round(pts * LINE_HEIGHT_FACTOR);
        FontMetrics plainMetrics = g.getFontMetrics(new Font(FAMILY, Font.PLAIN, pts));
        int ascent = plainMetrics.getAscent();
        int descent = plainMetrics.getDescent();

        List<List<Segment>> raw = wrap(runs, pts, bodyWidth, g);

        List<BodyLine> lines = new ArrayList<>();
        int y = bodyTop + ascent;
        for (List<Segment> segs : raw) {
            int width = 0;
            for (Segment s : segs) {
                width += g.getFontMetrics(s.font()).stringWidth(s.text());
            }
            List<Segment> positioned = new ArrayList<>(segs.size());
            int x = padding;
            for (Segment s : segs) {
                int segX = x;
                x += g.getFontMetrics(s.font()).stringWidth(s.text());
                positioned.add(new Segment(s.text(), s.font(), s.color(), s.underline(),
                        segX, y));
            }
            lines.add(new BodyLine(positioned, padding, y - ascent, padding + width, y + descent));
            y += lineHeight;
        }
        return lines;
    }

    /** The largest point size at which the widest single word still fits the column. */
    private static int widestWordPoints(List<Inline> runs, int bodyWidth, Graphics2D g) {
        String widest = "";
        for (Inline run : runs) {
            for (String word : run.text().split(" ")) {
                if (word.length() > widest.length()) {
                    widest = word;
                }
            }
        }
        if (widest.isBlank()) {
            return Integer.MAX_VALUE;
        }
        // measure with the widest bullet prefix so a numbered item cannot overflow
        int atHundred = g.getFontMetrics(new Font(FAMILY, Font.BOLD, 100)).stringWidth("99. " + widest);
        if (atHundred <= 0) {
            return Integer.MAX_VALUE;
        }
        return Math.max(MIN_BODY_POINTS, (int) Math.floor(100.0 * bodyWidth / atHundred));
    }

    /** Greedy word wrap over styled runs; returns lines of not-yet-positioned segments. */
    private static List<List<Segment>> wrap(List<Inline> runs, int pts, int maxWidth,
                                            Graphics2D g) {
        List<List<Segment>> lines = new ArrayList<>();
        List<Segment> current = new ArrayList<>();
        int currentWidth = 0;

        for (Inline run : runs) {
            Font font = font(run, pts);
            Color color = run.color() == 0 ? BODY_COLOR : new Color(run.color());
            if (run.lineBreak() && !current.isEmpty()) {
                lines.add(current);
                current = new ArrayList<>();
                currentWidth = 0;
            }
            String bullet = run.bullet() == null ? "" : run.bullet();
            String[] words = run.text().isEmpty() ? new String[0] : run.text().split(" ", -1);
            for (int i = 0; i < words.length; i++) {
                String word = words[i];
                if (word.isEmpty()) {
                    continue; // collapse runs of whitespace, as HTML does
                }
                String piece = bullet + word;
                bullet = "";
                int pieceWidth = g.getFontMetrics(font).stringWidth(piece);
                int spaceWidth = g.getFontMetrics(font).stringWidth(" ");
                boolean needsSpace = !current.isEmpty();
                if (needsSpace && currentWidth + spaceWidth + pieceWidth > maxWidth) {
                    lines.add(current);
                    current = new ArrayList<>();
                    currentWidth = 0;
                    needsSpace = false;
                }
                String text = needsSpace ? (" " + piece) : piece;
                int advance = (needsSpace ? spaceWidth : 0) + pieceWidth;
                current.add(new Segment(text, font, color, run.underline(), 0, 0));
                currentWidth += advance;
            }
        }
        if (!current.isEmpty()) {
            lines.add(current);
        }
        return lines;
    }

    private static Font font(Inline run, int pts) {
        int style = Font.PLAIN;
        if (run.bold()) {
            style |= Font.BOLD;
        }
        if (run.italic()) {
            style |= Font.ITALIC;
        }
        return new Font(FAMILY, style, pts);
    }

    private static String fitToWidth(Graphics2D g, Font font, String text, int maxWidth) {
        if (g.getFontMetrics(font).stringWidth(text) <= maxWidth) {
            return text;
        }
        String trimmed = text;
        while (trimmed.length() > 1
                && g.getFontMetrics(font).stringWidth(trimmed + "...") > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + "...";
    }
}
