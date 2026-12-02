package com.nosm.elearning.ariadne.runtime;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registration endpoint the in-world reg booth posts to when a learner picks a
 * map and asks to enlist. It answers a plain-text body rather than JSON because
 * the booth's {@code http_response} handler branches on the presence of the
 * {@code ENLISTED} / {@code REJECTED} substrings, not on the HTTP status.
 *
 * <p>The booth calls {@code POST /ariadne/Users?action=register&aKey=...&av=...}
 * (context path {@code /ariadne} gives this controller its {@code /Users} mapping).
 */
@RestController
public class RegistrationController {

    private final RegistrationStore store;

    public RegistrationController(RegistrationStore store) {
        this.store = store;
    }

    @PostMapping("/Users")
    public ResponseEntity<String> register(
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "aKey", required = false) String aKey,
            @RequestParam(value = "av", required = false) String av) {

        if (!"register".equals(action)) {
            return rejected("unknown action");
        }
        if (aKey == null || aKey.isBlank()) {
            return rejected("missing avatar key");
        }
        if (av == null || av.isBlank()) {
            return rejected("missing avatar name");
        }

        store.enlist(aKey.trim(), av.trim());
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .body("ENLISTED");
    }

    private static ResponseEntity<String> rejected(String reason) {
        return ResponseEntity.status(409)
                .contentType(MediaType.TEXT_PLAIN)
                .body("REJECTED: " + reason);
    }
}
