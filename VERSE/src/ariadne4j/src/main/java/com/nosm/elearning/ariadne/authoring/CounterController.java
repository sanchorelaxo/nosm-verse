package com.nosm.elearning.ariadne.authoring;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The counter surface under a map and the two writes that name a counter: the
 * effect a node applies when visited and the condition that guards a link. The
 * store owns name uniqueness and the lookup of a counter by name, so this
 * controller only shapes HTTP into store calls and parses the condition
 * operator, which it does case-insensitively before any store lookup so an
 * unsupported operator is refused with the 422 that lists the six names.
 *
 * <p>Auth is deferred to a later slice, so every route here is open, exactly as
 * the node, link and asset authoring routes are.
 */
@RestController
@RequestMapping("/api/authoring/maps/{slug}")
public class CounterController {

    private final MapStore store;

    public CounterController(MapStore store) {
        this.store = store;
    }

    @GetMapping("/counters")
    public List<Counter> list(@PathVariable String slug) {
        return store.counters(slug);
    }

    @PostMapping("/counters")
    public ResponseEntity<Counter> create(@PathVariable String slug, @RequestBody CounterCreate body) {
        Counter created = store.createCounter(slug, body.name(), body.startValue(),
                body.visible(), body.outOf());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/nodes/{id}/effects/{counter}")
    public NodeCounterEffect setEffect(@PathVariable String slug, @PathVariable int id,
                                       @PathVariable String counter, @RequestBody EffectSet body) {
        return store.setNodeEffect(slug, id, counter, body.delta());
    }

    @PutMapping("/links/{linkId}/condition")
    public MapLink setCondition(@PathVariable String slug, @PathVariable int linkId,
                                @RequestBody ConditionSet body) {
        ConditionOp op = ConditionOp.parse(body.op());
        return store.setLinkCondition(slug, linkId, body.counter(), op, body.value());
    }

    /** The body of {@code POST .../counters}: the name, start value, visibility and target. */
    public record CounterCreate(String name, int startValue, boolean visible, int outOf) {
    }

    /** The body of {@code PUT .../effects/{counter}}: the amount the counter moves by. */
    public record EffectSet(int delta) {
    }

    /** The body of {@code PUT .../condition}: the counter, its operator and the compared value. */
    public record ConditionSet(String counter, String op, int value) {
    }
}
