package com.nosm.elearning.ariadne.authoring;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The in-memory {@link MapStore}: a single {@link LinkedHashMap} keyed by slug
 * so insertion order is stable. It is the only implementation tests use, so no
 * test needs MongoDB.
 *
 * <p>Later tasks hang the per-map node, link and asset collections and their
 * counters off this store; this task fills the map shell only.
 */
public class InMemoryMapStore implements MapStore {

    private final Map<String, AuthoringMap> bySlug = new LinkedHashMap<>();

    @Override
    public Optional<AuthoringMap> map(String slug) {
        return Optional.ofNullable(bySlug.get(slug));
    }

    @Override
    public List<AuthoringMap> maps() {
        List<AuthoringMap> live = new ArrayList<>();
        for (AuthoringMap m : bySlug.values()) {
            if (m.status() != MapStatus.ARCHIVED) {
                live.add(m);
            }
        }
        return live;
    }

    @Override
    public AuthoringMap createMap(String name, String summary, String createdBy) {
        String slug = Slug.of(name);
        if (bySlug.containsKey(slug)) {
            throw AuthoringException.conflict("map " + slug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap m = new AuthoringMap(UUID.randomUUID().toString(), slug, name,
                summary, null, MapStatus.DRAFT, 1, false, createdBy, now, now);
        bySlug.put(slug, m);
        return m;
    }

    @Override
    public AuthoringMap renameMap(String slug, String name) {
        AuthoringMap m = require(slug);
        AuthoringMap renamed = new AuthoringMap(m.id(), m.slug(), name, m.summary(),
                m.startNodeId(), m.status(), m.revision(), m.current(), m.createdBy(),
                m.createdAt(), Instant.now());
        bySlug.put(slug, renamed);
        return renamed;
    }

    @Override
    public AuthoringMap duplicate(String slug, String newName) {
        AuthoringMap source = require(slug);
        String newSlug = Slug.of(newName);
        if (bySlug.containsKey(newSlug)) {
            throw AuthoringException.conflict("map " + newSlug + " already exists");
        }
        Instant now = Instant.now();
        AuthoringMap copy = new AuthoringMap(UUID.randomUUID().toString(), newSlug,
                newName, source.summary(), null, MapStatus.DRAFT, 1, false,
                source.createdBy(), now, now);
        bySlug.put(newSlug, copy);
        return copy;
    }

    @Override
    public AuthoringMap archive(String slug) {
        AuthoringMap m = require(slug);
        if (m.current()) {
            throw AuthoringException.conflict("map " + slug + " is current");
        }
        AuthoringMap archived = new AuthoringMap(m.id(), m.slug(), m.name(),
                m.summary(), m.startNodeId(), MapStatus.ARCHIVED, m.revision(),
                m.current(), m.createdBy(), m.createdAt(), Instant.now());
        bySlug.put(slug, archived);
        return archived;
    }

    private AuthoringMap require(String slug) {
        AuthoringMap m = bySlug.get(slug);
        if (m == null) {
            throw AuthoringException.notFound("map not found: " + slug);
        }
        return m;
    }
}
