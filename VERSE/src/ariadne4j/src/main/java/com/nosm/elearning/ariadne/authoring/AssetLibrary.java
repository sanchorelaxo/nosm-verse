package com.nosm.elearning.ariadne.authoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.nosm.elearning.ariadne.settings.SettingsStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Read-only view of the downloaded asset corpus, one folder per Ariadne asset
 * type. The folder decides its own shape:
 *
 *   collections - the type folder holds subdirectories (an unzipped pack). The
 *                 author picks the directory name, usually the collection name.
 *   files       - the type folder holds loose files (SLObject meshes). The
 *                 author picks the file name.
 *
 * The decision is made here, once, so the page never has to guess.
 */
@Component
public class AssetLibrary {

    public static final String COLLECTIONS = "collections";
    public static final String FILES = "files";
    /** Unpacked pack directories and loose files living in the same type folder. */
    public static final String MIXED = "mixed";

    /** Preview images live in this subfolder of every type folder. */
    public static final String IMAGES = "images";

    private static final List<String> IMAGE_EXT = List.of(".jpg", ".jpeg", ".png");

    /**
     * One pickable entry. {@code preview} is the image file name inside
     * {@code <type>/images/}, or null when the corpus has no picture for it.
     */
    public record Entry(String name, String kind, long size, int files, String preview) {}

    public record Listing(String type, String kind, List<Entry> entries) {}

    /**
     * One asset type the editor may offer. {@code hasFolder} is false for the
     * folder-less runtime types (VPDText, Scene, Bundle), which the page sends
     * without a library lookup.
     */
    public record TypeInfo(String name, boolean hasFolder, String family) {}


    private final SettingsStore settings;
    private final String fallback;

    public AssetLibrary(SettingsStore settings,
                        @Value("${ariadne.assets.dir:}") String assetsDir) {
        this.settings = settings;
        this.fallback = assetsDir == null ? "" : assetsDir.trim();
    }

    /** The directory an operator picked in settings, else the configured default. */
    public String root() {
        String configured = settings.load().value("assetsDir");
        String dir = (configured == null || configured.isBlank()) ? fallback : configured.trim();
        return dir.isBlank() ? "." : dir;
    }

    /**
     * The types the editor may offer, in the order it lists them: the corpus
     * folders whose name carries the SL/VPD prefix, sorted, then the
     * folder-less runtime types (VPDText, Scene, Bundle). A folder with nothing
     * to pick is left out, so the selector never opens onto a blank list.
     * Resolved per call, because the folder lives in settings and a new corpus
     * folder must take effect without a restart.
     */
    public List<TypeInfo> types() {
        List<TypeInfo> out = new ArrayList<>();
        Path root = Path.of(root());
        if (Files.isDirectory(root)) {
            readEntries(root).stream()
                    .filter(Files::isDirectory)
                    .filter(AssetLibrary::hasContents)
                    .map(p -> p.getFileName().toString())
                    .filter(AssetTypeRules::isFolderType)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(name -> out.add(new TypeInfo(name, true, AssetTypeRules.familyOf(name))));
        }
        for (String name : AssetTypeRules.FOLDERLESS) {
            out.add(new TypeInfo(name, false, AssetTypeRules.familyOf(name)));
        }
        return out;
    }

    /**
     * Whether a type folder holds anything an author could pick: a subdirectory
     * that is not the {@code images/} preview folder, or a loose file. Hidden
     * names do not count. The predicate mirrors {@link #list(String)}, so a type
     * is offered exactly when opening it shows at least one entry.
     */
    private static boolean hasContents(Path folder) {
        for (Path entry : readEntries(folder)) {
            if (Files.isDirectory(entry)) {
                if (!IMAGES.equals(entry.getFileName().toString())) {
                    return true;
                }
            } else if (Files.isRegularFile(entry)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Listings are resolved per call because the folder lives in settings and a
     * write must take effect without a restart.
     */
    public Optional<Listing> list(String type) {
        if (!AssetTypeRules.isFolderType(type)) {
            return Optional.empty();
        }
        Path folder = Path.of(root()).resolve(type);
        if (!Files.isDirectory(folder)) {
            return Optional.of(new Listing(type, FILES, List.of()));
        }

        List<Path> dirs = readEntries(folder).stream()
                .filter(Files::isDirectory)
                .filter(p -> !IMAGES.equals(p.getFileName().toString()))
                .sorted(Comparator.comparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<Entry> entries = new ArrayList<>();
        for (Path d : dirs) {
            long[] totals = sizeAndCount(d);
            String name = d.getFileName().toString();
            entries.add(new Entry(name, COLLECTIONS, totals[0], (int) totals[1], preview(folder, name)));
        }

        List<Path> files = readEntries(folder).stream()
                .filter(Files::isRegularFile)
                .sorted((a, b) -> a.getFileName().toString()
                        .compareToIgnoreCase(b.getFileName().toString()))
                .toList();
        for (Path file : files) {
            String name = file.getFileName().toString();
            entries.add(new Entry(name, FILES, size(file), 0, preview(folder, name)));
        }

        String kind = dirs.isEmpty() ? FILES : (files.isEmpty() ? COLLECTIONS : MIXED);
        return Optional.of(new Listing(type, kind, entries));
    }

    /** The preview image for one entry, or empty when the corpus has none. */
    public Optional<Path> image(String type, String name) {
        if (!AssetTypeRules.isFolderType(type) || !isPlainName(name)) {
            return Optional.empty();
        }
        Path folder = Path.of(root()).resolve(type);
        String preview = preview(folder, name);
        return preview == null ? Optional.empty() : Optional.of(folder.resolve(IMAGES).resolve(preview));
    }

    /** Preview file name for an entry: matching stem, first image extension wins. */
    private static String preview(Path typeFolder, String entryName) {
        String stem = entryName;
        int dot = entryName.lastIndexOf('.');
        if (dot > 0) {
            stem = entryName.substring(0, dot);
        }
        Path images = typeFolder.resolve(IMAGES);
        if (!Files.isDirectory(images)) {
            return null;
        }
        for (String ext : IMAGE_EXT) {
            Path candidate = images.resolve(stem + ext);
            if (Files.isRegularFile(candidate) && candidate.normalize().startsWith(images.normalize())) {
                return candidate.getFileName().toString();
            }
        }
        return null;
    }

    /** Resolves one entry of a listing, refusing anything that escapes the folder. */
    public Optional<Entry> find(String type, String name) {
        if (!isPlainName(name)) {
            return Optional.empty();
        }
        return list(type).flatMap(l -> l.entries().stream()
                .filter(e -> e.name().equals(name))
                .findFirst());
    }

    private static boolean isPlainName(String name) {
        return name != null
                && !name.isBlank()
                && !name.startsWith(".")
                && !name.contains("/")
                && !name.contains("\\")
                && !name.equals("..");
    }

    private static List<Path> readEntries(Path folder) {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path p : stream) {
                if (!p.getFileName().toString().startsWith(".")) {
                    out.add(p);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static long[] sizeAndCount(Path dir) {
        long size = 0;
        long count = 0;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                if (Files.isRegularFile(p) && !p.getFileName().toString().startsWith(".")) {
                    size += size(p);
                    count++;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new long[]{size, count};
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0L;
        }
    }
}
