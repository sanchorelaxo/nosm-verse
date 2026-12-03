package com.nosm.elearning.ariadne.settings;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Serves and edits instance settings. The write is unauthenticated in slice 1
 * because there are no roles yet; it must stay on the authoring host until slice
 * 3 puts it behind the publisher role.
 */
@RestController
public class SettingsController {

    // The controller compiles its text budget in (controller.lsl:862), so the page
    // shows it read only and a write is refused as method-not-allowed, not 404.
    private static final Set<String> READ_ONLY_KEYS = Set.of("textBudget");

    private static final String XML = "application/xml;charset=UTF-8";

    // Every response in the contract starts with this prologue (plan Global
    // Constraints); the node writer and the settings document declare it too.
    private static final String XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    private final SettingsStore store;
    private final SettingsXmlWriter writer;

    public SettingsController(SettingsStore store, SettingsXmlWriter writer) {
        this.store = store;
        this.writer = writer;
    }

    @GetMapping(value = "/api/settings", produces = XML)
    public String document() {
        return writer.toXml(store.load());
    }

    @PutMapping(value = "/api/settings/{key}", produces = XML)
    public ResponseEntity<String> write(@PathVariable String key, @RequestParam String value) {
        if (READ_ONLY_KEYS.contains(key)) {
            return ResponseEntity.status(405)
                    .body(errorDocument(405, key + " is compiled in and cannot be changed"));
        }
        if (!SettingsDefaults.values().containsKey(key)) {
            return ResponseEntity.status(404)
                    .body(errorDocument(404, "unknown setting: " + key));
        }
        Optional<String> refusal = SettingsRules.errorFor(key, value);
        if (refusal.isPresent()) {
            return ResponseEntity.status(422).body(errorDocument(422, refusal.get()));
        }
        // A path that does not exist would leave the editor picker silently
        // empty, so refuse it here where the operator can see the reason.
        if (key.equals("assetsDir") && value != null && !value.isBlank()
                && !Files.isDirectory(Path.of(value.trim()))) {
            return ResponseEntity.status(422)
                    .body(errorDocument(422, "assetsDir folder not found: " + value.trim()));
        }
        Map<String, String> merged = new LinkedHashMap<>(store.load().values());
        merged.put(key, value);
        store.save(new InstanceSettings(merged));
        return ResponseEntity.ok(XML_DECLARATION
                + "<setting name=\"" + SettingsXmlWriter.escape(key)
                + "\" value=\"" + SettingsXmlWriter.escape(value) + "\" />");
    }

    private String errorDocument(int code, String text) {
        return XML_DECLARATION
                + "<error code=\"" + code + "\">" + SettingsXmlWriter.escape(text) + "</error>";
    }
}
