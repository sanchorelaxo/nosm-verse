package com.nosm.elearning.ariadne.scene;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Component
public class SceneLedger {

    private final Path dir;
    private final ObjectMapper mapper;

    @Autowired
    public SceneLedger(@Value("${ariadne.oar.dir}") String dir) {
        this(Path.of(dir), new ObjectMapper());
    }

    SceneLedger(Path dir) {
        this(dir, new ObjectMapper());
    }

    private SceneLedger(Path dir, ObjectMapper mapper) {
        this.dir = dir;
        this.mapper = mapper;
    }

    public Path ledgerPath(String filename) {
        return dir.resolve(stripArchiveSuffix(filename) + ".ledger.json");
    }

    public List<String> read(String filename) {
        Path path = ledgerPath(filename);
        if (!Files.isRegularFile(path)) {
            return List.of();
        }
        try {
            return mapper.readValue(path.toFile(), new TypeReference<List<String>>() {});
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read scene ledger: " + path, e);
        }
    }

    public void write(String filename, List<String> uuids) {
        Path path = ledgerPath(filename);
        try {
            mapper.writeValue(path.toFile(), uuids);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write scene ledger: " + path, e);
        }
    }

    public void delete(String filename) {
        Path path = ledgerPath(filename);
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete scene ledger: " + path, e);
        }
    }

    private static String stripArchiveSuffix(String filename) {
        if (filename.endsWith(".oar")) {
            return filename.substring(0, filename.length() - ".oar".length());
        }
        if (filename.endsWith(".tgz")) {
            return filename.substring(0, filename.length() - ".tgz".length());
        }
        return filename;
    }
}
