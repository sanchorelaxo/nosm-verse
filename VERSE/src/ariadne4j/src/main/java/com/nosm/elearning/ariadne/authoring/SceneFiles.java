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
 * Lists the region scene archives (OAR) an author may pick, each with its size
 * and an optional preview thumbnail. Read-only I/O over the scene folder; the
 * runtime exposes the images over HTTP separately.
 */
@Component
public class SceneFiles {

    /** One scene archive and its optional preview thumbnail filename. */
    public record SceneFile(String name, long sizeBytes, String preview) {}

    private final Path dir;

    public SceneFiles(@Value("${ariadne.oar.dir}") String oarDir) {
        this.dir = Path.of(oarDir);
    }

    public List<SceneFile> list() {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isRegularFile)
                    .map(Path::getFileName)
                    .map(Path::toString)
                    .filter(SceneFiles::isArchive)
                    .map(this::toSceneFile)
                    .sorted(Comparator.comparing(SceneFile::name))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean isArchive(String name) {
        return name.endsWith(".oar") || name.endsWith(".tgz");
    }

    /**
     * Resolves a bare archive filename against the scene folder, rejecting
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

    private SceneFile toSceneFile(String name) {
        long size;
        try {
            size = Files.size(dir.resolve(name));
        } catch (IOException e) {
            size = 0L;
        }
        return new SceneFile(name, size, previewFor(name));
    }

    private String previewFor(String name) {
        String base = name.endsWith(".oar")
                ? name.substring(0, name.length() - ".oar".length())
                : name.substring(0, name.length() - ".tgz".length());
        String image = base + ".jpg";
        return Files.isRegularFile(dir.resolve("images").resolve(image)) ? image : null;
    }
}
