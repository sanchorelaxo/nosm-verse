package com.nosm.elearning.ariadne.authoring;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The publish surface under a map: validate, publish, rollback and unpublish,
 * plus the revision read the diff view of slice 3 needs.
 *
 * <p>Publishing is the only guarded write: the controller first runs
 * {@link MapValidator} over the live draft and, when there is any fault, answers
 * {@code 422} with the whole {@code {"errors":[...]}} list and stores nothing;
 * only a clean draft reaches {@link MapStore#publish}, which copies it into an
 * immutable revision. {@code rollback} pins the map to an earlier snapshot and
 * {@code unpublish} returns it to draft. None of the three ever sets
 * {@code current}.
 *
 * <p>Auth is deferred to a later slice, so the routes are open, exactly as the
 * node, link, asset and counter authoring routes are.
 */
@RestController
@RequestMapping("/api/authoring/maps/{slug}")
public class PublishController {

    private final MapStore store;
    private final MapValidator validator;
    private final TextImagePublisher images;

    public PublishController(MapStore store, MapValidator validator, TextImagePublisher images) {
        this.store = store;
        this.validator = validator;
        this.images = images;
    }

    @PostMapping("/validate")
    public ValidationResult validate(@PathVariable String slug) {
        List<ValidationError> errors = validateDraft(slug);
        return new ValidationResult(errors.isEmpty(), errors);
    }

    /**
     * Publishes the map's draft as a fresh immutable revision. An invalid draft
     * is refused with every fault, so the editor can show them all at once. A
     * clean draft is frozen first, then its text cards are drawn from that very
     * snapshot, so the images always match the revision that was just stored.
     */
    @PostMapping("/publish")
    public ResponseEntity<Object> publish(@PathVariable String slug) {
        List<ValidationError> errors = validateDraft(slug);
        if (!errors.isEmpty()) {
            return ResponseEntity.unprocessableEntity().body(new InvalidMap(errors));
        }
        AuthoringMap published = store.publish(slug);
        images.render(slug, published.revision());
        return ResponseEntity.ok(published);
    }

    @PostMapping("/rollback")
    public AuthoringMap rollback(@PathVariable String slug, @RequestBody RollbackRequest body) {
        return store.rollback(slug, body.revision());
    }

    @PostMapping("/unpublish")
    public AuthoringMap unpublish(@PathVariable String slug) {
        return store.unpublish(slug);
    }

    /** The nodes frozen into the snapshot stored under {@code revision}. */
    @GetMapping("/revisions/{revision}/nodes")
    public List<MapNode> revisionNodes(@PathVariable String slug, @PathVariable int revision) {
        return store.published(slug, revision)
                .orElseThrow(() -> AuthoringException.notFound("revision not found: " + revision))
                .nodes();
    }

    private List<ValidationError> validateDraft(String slug) {
        DraftMap draft = store.draft(slug)
                .orElseThrow(() -> AuthoringException.notFound("map not found: " + slug));
        return validator.validate(draft);
    }

    /** The body of {@code POST .../validate}: whether the map may publish, and why not. */
    public record ValidationResult(boolean valid, List<ValidationError> errors) {
    }

    /** The body of a refused {@code POST .../publish}: every fault the validator found. */
    public record InvalidMap(List<ValidationError> errors) {
    }

    /** The body of {@code POST .../rollback}: the revision to pin the map to. */
    public record RollbackRequest(int revision) {
    }
}
