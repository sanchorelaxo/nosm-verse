package com.nosm.elearning.ariadne.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sanitises and parses the small safe HTML subset that node text is allowed to
 * carry. Node text is plain text by default; when an author uses the rich text
 * editor it becomes markup over the same subset.
 *
 * <p>Safe markup keeps only inline formatting ({@code b strong i em u}), line
 * breaks ({@code br}, and {@code p} normalised to breaks), flat lists
 * ({@code ul ol li}) and a colour on {@code span}. Every other tag is dropped.
 * Elements that cannot hold safe content ({@code script}, {@code style},
 * {@code iframe}, {@code object}, {@code embed}, and their kin) are dropped
 * together with their contents, so nothing hostile survives to the renderer.
 *
 * <p>Two faces: {@link #sanitize(String)} writes the stored value, and
 * {@link #parse(String)} reads it back as styled runs. A bare {@code <} not
 * followed by a letter or slash stays literal text, so existing plain-text
 * nodes such as {@code "BP < 90 & falling"} pass through unchanged.
 */
public final class RichText {

    private static final Set<String> KEEP = Set.of(
            "b", "strong", "i", "em", "u", "br", "p", "ul", "ol", "li", "span");

    private static final Set<String> DROP = Set.of(
            "script", "style", "iframe", "object", "embed", "applet", "link",
            "meta", "title", "head", "body", "html", "img", "input", "form",
            "textarea", "select", "option", "svg", "math", "video", "audio",
            "canvas", "template");

    private static final Pattern TAG = Pattern.compile("<[a-zA-Z/!][^>]*>");
    private static final Pattern COLOR = Pattern.compile(
            "color\\s*:\\s*(#[0-9a-fA-F]{3,8}|rgba?\\([^)]*\\)|[a-zA-Z]+)");
    private static final Pattern DATA_LIST = Pattern.compile(
            "data-list\\s*=\\s*[\"']?([a-zA-Z]+)");

    /** Tags that mean the same thing, so a close may name the other spelling. */
    private static final Map<String, List<String>> SYNONYMS = Map.of(
            "b", List.of("strong"),
            "strong", List.of("b"),
            "i", List.of("em"),
            "em", List.of("i"),
            "ul", List.of("ol"),
            "ol", List.of("ul"));

    private RichText() {
    }

    /** Returns the sanitised safe-subset markup, or {@code ""} for null/blank. */
    public static String sanitize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length());
        Deque<String> open = new ArrayDeque<>();
        List<Tok> toks = tokenize(input);
        int drop = 0;
        for (int i = 0; i < toks.size(); i++) {
            Tok tok = toks.get(i);
            if (tok instanceof Text text) {
                if (drop == 0) {
                    out.append(decode(text.raw()));
                }
                continue;
            }
            Tag tag = (Tag) tok;
            String name = tag.name();
            if (drop > 0) {
                if (tag.close()) {
                    drop--;
                }
                continue;
            }
            if (DROP.contains(name)) {
                if (!tag.close() && !tag.selfClose()) {
                    drop++;
                }
                continue;
            }
            if (tag.close()) {
                closeTag(open, out, name);
                continue;
            }
            if (name.equals("br")) {
                out.append("<br/>");
                continue;
            }
            if (name.equals("p")) {
                lineBreak(out);
                continue;
            }
            if (name.equals("span")) {
                int color = extractColor(tag.attrs());
                if (color != 0) {
                    out.append("<span style=\"color:").append(hex(color)).append("\">");
                    open.push("span");
                }
                continue;
            }
            String kind = listKind(tag.attrs());
            if (kind == null && (name.equals("ol") || name.equals("ul"))) {
                kind = listKindInside(toks, i);
            }
            String canonical = canonical(name, kind);
            if (KEEP.contains(canonical)) {
                if (canonical.equals("ul") || canonical.equals("ol")) {
                    lineBreak(out);
                }
                out.append('<').append(canonical).append('>');
                open.push(canonical);
            }
        }
        while (!open.isEmpty()) {
            out.append("</").append(open.pop()).append('>');
        }
        return out.toString();
    }

    /** Returns the tag-stripped plain text, with entities decoded. */
    public static String plain(String markup) {
        if (markup == null || markup.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(markup.length());
        int drop = 0;
        for (Tok tok : tokenize(markup)) {
            if (tok instanceof Text text) {
                if (drop == 0) {
                    out.append(decode(text.raw()));
                }
            } else {
                Tag tag = (Tag) tok;
                if (DROP.contains(tag.name())) {
                    if (tag.close()) {
                        drop = Math.max(0, drop - 1);
                    } else if (!tag.selfClose()) {
                        drop++;
                    }
                }
            }
        }
        return out.toString();
    }

    /** Parses safe-subset markup into styled runs. */
    public static List<Inline> parse(String markup) {
        Parser p = new Parser();
        if (markup == null || markup.isEmpty()) {
            return p.out;
        }
        boolean ordered = false;
        int order = 0;
        int drop = 0;
        for (Tok tok : tokenize(markup)) {
            if (tok instanceof Text text) {
                if (drop == 0) {
                    p.text(decode(text.raw()));
                }
                continue;
            }
            Tag tag = (Tag) tok;
            String name = tag.name();
            if (drop > 0) {
                if (tag.close()) {
                    drop--;
                }
                continue;
            }
            if (DROP.contains(name)) {
                if (tag.close()) {
                    drop = Math.max(0, drop - 1);
                } else if (!tag.selfClose()) {
                    drop++;
                }
                continue;
            }
            if (tag.close()) {
                p.emit();
                switch (name) {
                    case "b", "strong" -> p.bold = Math.max(0, p.bold - 1);
                    case "i", "em" -> p.italic = Math.max(0, p.italic - 1);
                    case "u" -> p.underline = Math.max(0, p.underline - 1);
                    case "span" -> p.popColor();
                    case "ul", "ol" -> { p.lineStart = true; ordered = false; }
                    default -> { }
                }
                continue;
            }
            switch (name) {
                case "br", "p" -> { p.emit(); p.lineStart = true; }
                case "b", "strong" -> { p.emit(); p.bold++; }
                case "i", "em" -> { p.emit(); p.italic++; }
                case "u" -> { p.emit(); p.underline++; }
                case "span" -> { p.emit(); p.pushColor(extractColor(tag.attrs())); }
                case "ul" -> { p.emit(); ordered = false; }
                case "ol" -> { p.emit(); ordered = true; order = 0; }
                case "li" -> {
                    p.emit();
                    p.lineStart = true;
                    order = ordered ? order + 1 : 0;
                    p.bullet = ordered ? order + ". " : "\u2022 ";
                }
                default -> { }
            }
        }
        p.emit();
        return p.out;
    }

    private static void closeTag(Deque<String> open, StringBuilder out, String name) {
        String target = resolveOpen(open, name);
        if (target == null) {
            // The element was dropped on the way in, so its close closes nothing.
            return;
        }
        while (!open.isEmpty() && !open.peek().equals(target)) {
            out.append("</").append(open.pop()).append('>');
        }
        if (!open.isEmpty()) {
            out.append("</").append(open.pop()).append('>');
        }
    }

    private static String resolveOpen(Deque<String> open, String name) {
        if (open.contains(name)) {
            return name;
        }
        for (String alt : SYNONYMS.getOrDefault(name, List.of())) {
            if (open.contains(alt)) {
                return alt;
            }
        }
        return null;
    }

    /**
     * Maps a kept tag onto the single spelling that is stored: {@code strong} is
     * written as {@code b}, {@code em} as {@code i}, and a list is written as the
     * kind its {@code data-list} attribute names, so the bullet list an editor
     * encodes as {@code <ol data-list="bullet">} is stored as {@code <ul>}.
     */
    private static String canonical(String name, String kind) {
        return switch (name) {
            case "strong" -> "b";
            case "em" -> "i";
            case "ol" -> "bullet".equals(kind) ? "ul" : "ol";
            case "ul" -> "ordered".equals(kind) ? "ol" : "ul";
            default -> name;
        };
    }

    /**
     * Returns the list kind the items name, so an {@code <ol>} whose items say
     * {@code data-list="bullet"} is stored as the unordered list it really is.
     */
    private static String listKindInside(List<Tok> toks, int from) {
        for (int i = from + 1; i < toks.size(); i++) {
            if (toks.get(i) instanceof Tag tag) {
                if (tag.close() && (tag.name().equals("ol") || tag.name().equals("ul"))) {
                    return null;
                }
                if (tag.name().equals("li")) {
                    String kind = listKind(tag.attrs());
                    if (kind != null) {
                        return kind;
                    }
                }
            }
        }
        return null;
    }

    private static String listKind(String attrs) {
        if (attrs == null || attrs.isEmpty()) {
            return null;
        }
        Matcher m = DATA_LIST.matcher(attrs);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    /** Puts the next block on its own line without opening with a blank one. */
    private static void lineBreak(StringBuilder out) {
        int n = out.length();
        if (n == 0 || (n >= 5 && "<br/>".contentEquals(out.subSequence(n - 5, n)))) {
            return;
        }
        out.append("<br/>");
    }

    /** Accumulates the formatted runs of a single node body. */
    private static final class Parser {
        final List<Inline> out = new ArrayList<>();
        final StringBuilder buf = new StringBuilder();
        final Deque<Integer> colors = new ArrayDeque<>();
        int bold;
        int italic;
        int underline;
        String bullet;
        boolean lineStart;

        Parser() {
            colors.push(0);
        }

        void text(String t) {
            buf.append(t);
        }

        void pushColor(int color) {
            colors.push(color);
        }

        void popColor() {
            if (colors.size() > 1) {
                colors.pop();
            }
        }

        void emit() {
            if (buf.length() == 0) {
                return;
            }
            out.add(new Inline(buf.toString(), bold > 0, italic > 0, underline > 0,
                    colors.peek(), lineStart, bullet));
            buf.setLength(0);
            lineStart = false;
            bullet = null;
        }
    }

    // --- tokeniser ---------------------------------------------------------

    private sealed interface Tok {
    }

    private record Text(String raw) implements Tok {
    }

    private record Tag(String name, boolean close, boolean selfClose, String attrs) implements Tok {
    }

    private static List<Tok> tokenize(String s) {
        List<Tok> out = new ArrayList<>();
        Matcher m = TAG.matcher(s);
        int i = 0;
        while (m.find()) {
            if (m.start() > i) {
                out.add(new Text(s.substring(i, m.start())));
            }
            out.add(parseTag(m.group()));
            i = m.end();
        }
        if (i < s.length()) {
            out.add(new Text(s.substring(i)));
        }
        return out;
    }

    private static Tag parseTag(String raw) {
        String inner = raw.substring(1, raw.length() - 1).trim();
        boolean close = inner.startsWith("/");
        if (close) {
            inner = inner.substring(1).trim();
        }
        boolean selfClose = inner.endsWith("/");
        if (selfClose) {
            inner = inner.substring(0, inner.length() - 1).trim();
        }
        int sp = indexOfSpace(inner);
        String name = sp < 0 ? inner : inner.substring(0, sp);
        String attrs = sp < 0 ? "" : inner.substring(sp).trim();
        name = name.toLowerCase(Locale.ROOT);
        return new Tag(name, close, selfClose || name.equals("br"), attrs);
    }

    private static int indexOfSpace(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                return i;
            }
        }
        return -1;
    }

    // --- entity and colour handling ---------------------------------------

    private static final Pattern ENTITY = Pattern.compile(
            "&(amp|lt|gt|quot|apos|nbsp);|&#(x?[0-9a-fA-F]+);");

    private static String decode(String raw) {
        if (raw.indexOf('&') < 0) {
            return raw;
        }
        StringBuilder out = new StringBuilder(raw.length());
        Matcher m = ENTITY.matcher(raw);
        int i = 0;
        while (m.find()) {
            out.append(raw, i, m.start());
            out.append(entityValue(m.group(1), m.group(2)));
            i = m.end();
        }
        out.append(raw, i, raw.length());
        return out.toString();
    }

    private static String entityValue(String named, String numeric) {
        if (numeric != null) {
            return numeric.startsWith("x") || numeric.startsWith("X")
                    ? Character.toString((char) Integer.parseInt(numeric.substring(1), 16))
                    : Character.toString((char) Integer.parseInt(numeric));
        }
        return switch (named) {
            case "amp" -> "&";
            case "lt" -> "<";
            case "gt" -> ">";
            case "quot" -> "\"";
            case "apos" -> "'";
            case "nbsp" -> " ";
            default -> named;
        };
    }

    private static int extractColor(String attrs) {
        if (attrs == null || attrs.isEmpty()) {
            return 0;
        }
        Matcher m = COLOR.matcher(attrs);
        return m.find() ? parseColor(m.group(1)) : 0;
    }

    private static int parseColor(String value) {
        String v = value.trim();
        if (v.regionMatches(true, 0, "rgb", 0, 3)) {
            return parseRgb(v);
        }
        if (v.startsWith("#")) {
            String hex = value.substring(1);
            if (hex.length() == 3) {
                hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1)
                        + hex.charAt(2) + hex.charAt(2);
            }
            if (hex.length() != 6) {
                return 0;
            }
            try {
                return Integer.parseInt(hex, 16);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "black" -> 0x000000;
            case "white" -> 0xFFFFFF;
            case "red" -> 0xFF0000;
            case "green" -> 0x008000;
            case "blue" -> 0x0000FF;
            case "yellow" -> 0xFFFF00;
            case "orange" -> 0xFFA500;
            case "purple" -> 0x800080;
            case "cyan" -> 0x00FFFF;
            case "magenta" -> 0xFF00FF;
            case "gray", "grey" -> 0x808080;
            default -> 0;
        };
    }

    private static String hex(int rgb) {
        return String.format("#%06x", rgb & 0xFFFFFF);
    }

    /** Reads {@code rgb(r, g, b)} or {@code rgba(r, g, b, a)}, ignoring alpha. */
    private static int parseRgb(String value) {
        int open = value.indexOf('(');
        int close = value.lastIndexOf(')');
        if (open < 0 || close <= open) {
            return 0;
        }
        String[] parts = value.substring(open + 1, close).split(",");
        if (parts.length < 3) {
            return 0;
        }
        try {
            return (channel(parts[0]) << 16) | (channel(parts[1]) << 8) | channel(parts[2]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int channel(String raw) {
        String part = raw.trim();
        float value = part.endsWith("%")
                ? Float.parseFloat(part.substring(0, part.length() - 1)) * 255f / 100f
                : Float.parseFloat(part);
        return Math.max(0, Math.min(255, Math.round(value)));
    }
}
