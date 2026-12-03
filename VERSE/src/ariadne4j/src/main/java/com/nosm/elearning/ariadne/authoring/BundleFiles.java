package com.nosm.elearning.ariadne.authoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The Bundle lane's file reader: the inventory archives (IAR) an author may
 * attach, each with its size and an optional preview thumbnail. It is the twin
 * of {@link SceneFiles}; only the extension and the folder differ.
 */
@Component
public class BundleFiles {

    /** One inventory archive and its optional preview thumbnail filename. */
    public record BundleFile(String name, long sizeBytes, String preview) {}

    private static final String EXT = ".iar";

    private final Path dir;

    public BundleFiles(@Value("${ariadne.iars.dir}") String iarDir) {
        this.dir = Path.of(iarDir);
    }

    public List<BundleFile> list() {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.list(dir)) {
            return paths
                    .filter(Files::isRegularFile)
                    .map(Path::getFileName)
                    .map(Path::toString)
                    .filter(BundleFiles::isArchive)
                    .map(this::toBundleFile)
                    .sorted(Comparator.comparing(BundleFile::name))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean isArchive(String name) {
        return name.endsWith(EXT);
    }

    /**
     * Resolves a bare {@code .iar} filename against the bundle folder, rejecting
     * anything null, non-archival, or carrying path separators or a {@code ..}.
     */
    public Optional<Path> resolve(String filename) {
        if (filename == null
                || !isArchive(filename)
                || filename.contains("/")
                || filename.contains("\\")
                || filename.contains("..")) {
            return Optional.empty();
        }
        return Optional.of(dir.resolve(filename));
    }

    private BundleFile toBundleFile(String name) {
        long size;
        try {
            size = Files.size(dir.resolve(name));
        } catch (IOException e) {
            size = 0L;
        }
        return new BundleFile(name, size, previewOf(name));
    }

    private String previewOf(String name) {
        String base = name.substring(0, name.length() - EXT.length());
        String jpg = base + ".jpg";
        if (Files.isRegularFile(dir.resolve("images").resolve(jpg))) {
            return jpg;
        }
        String png = base + ".png";
        if (Files.isRegularFile(dir.resolve("images").resolve(png))) {
            return png;
        }
        return null;
    }
}
