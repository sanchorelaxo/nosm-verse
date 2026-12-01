package com.nosm.elearning.ariadne.authoring;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The publish surface under a map. This task ships only the validate route:
 * it reads the map's current draft, runs {@link MapValidator} over it and
 * answers {@code 200} with {@code {"valid":..., "errors":[...]}}. The void is
 * the editor's "check before publish" button; task 9 adds publish, rollback and
 * unpublish here.
 *
 * <p>Auth is deferred to a later slice, so the route is open, exactly as the
 * node, link, asset and counter authoring routes are.
 */
@RestController
@RequestMapping("/api/authoring/maps/{slug}")
public class PublishController {

    private final MapStore store;
    private final MapValidator validator;

    public PublishController(MapStore store, MapValidator validator) {
        this.store = store;
        this.validator = validator;
    }

    @PostMapping("/validate")
    public ValidationResult validate(@PathVariable String slug) {
        DraftMap draft = store.draft(slug)
                .orElseThrow(() -> AuthoringException.notFound("map not found: " + slug));
        List<ValidationError> errors = validator.validate(draft);
        return new ValidationResult(errors.isEmpty(), errors);
    }

    /** The body of {@code POST .../validate}: whether the map may publish, and why not. */
    public record ValidationResult(boolean valid, List<ValidationError> errors) {
    }
}
