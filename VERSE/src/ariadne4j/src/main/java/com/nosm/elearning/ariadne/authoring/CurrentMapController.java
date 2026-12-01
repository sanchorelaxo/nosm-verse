package com.nosm.elearning.ariadne.authoring;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The route that pins the map the in-world runtime serves. It is a thin
 * translation over {@link MapStore#setCurrent(String)}: a published map becomes
 * current and any other map stops being current; a draft is refused with the
 * store's 422.
 *
 * <p>The explicit bean name keeps this controller apart from the legacy
 * {@code runtime} controllers if their simple names ever collide.
 */
@RestController("authoringCurrentMapController")
@RequestMapping("/api/authoring/current")
public class CurrentMapController {

    private final MapStore store;

    public CurrentMapController(MapStore store) {
        this.store = store;
    }

    /** The body of {@code POST /api/authoring/current}: the slug to make current. */
    public record CurrentMapRequest(String slug) {
    }

    @PostMapping
    public AuthoringMap setCurrent(@RequestBody CurrentMapRequest body) {
        return store.setCurrent(body.slug());
    }
}
