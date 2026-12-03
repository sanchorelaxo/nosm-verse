package com.nosm.elearning.ariadne.settings;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A JSON file the operator can inspect. Nothing is cached: {@link #load()}
 * re-reads and {@link #save(InstanceSettings)} does not retain a snapshot, so one
 * write changes every reader at once. A missing file is a valid instance
 * (defaults), but a malformed one fails loudly.
 */
public class JsonFileSettingsStore implements SettingsStore {

    private final Path path;
    private final Map<String, String> defaults;
    private final ObjectMapper mapper = new ObjectMapper();

    public JsonFileSettingsStore(Path path) {
        this(path, Map.of());
    }

    /**
     * @param runtimeDefaults values that outrank {@link SettingsDefaults}, used
     *     for keys whose default is a property (the asset corpus folder).
     */
    public JsonFileSettingsStore(Path path, Map<String, String> runtimeDefaults) {
        this.path = path;
        this.defaults = runtimeDefaults;
    }

    @Override
    public InstanceSettings load() {
        Map<String, String> merged = baseline();
        if (!Files.exists(path)) {
            return new InstanceSettings(merged);
        }
        Map<String, String> stored;
        try {
            stored = mapper.readValue(Files.readAllBytes(path),
                    new TypeReference<Map<String, String>>() { });
        } catch (IOException e) {
            throw new IllegalStateException("settings not readable: " + path, e);
        }
        for (Map.Entry<String, String> entry : stored.entrySet()) {
            if (merged.containsKey(entry.getKey())) {
                merged.put(entry.getKey(), entry.getValue());
            }
        }
        return new InstanceSettings(merged);
    }

    /** Declared defaults, with runtime defaults layered over them. */
    private Map<String, String> baseline() {
        Map<String, String> out = new LinkedHashMap<>(SettingsDefaults.values());
        out.putAll(defaults);
        return out;
    }

    @Override
    public void save(InstanceSettings settings) {
        Map<String, String> out = baseline();
        for (String key : out.keySet()) {
            String value = settings.value(key);
            if (value != null) {
                out.put(key, value);
            }
        }
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = Files.createTempFile(parent, "settings", ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), out);
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException("settings not writable: " + path, e);
        }
    }
}
