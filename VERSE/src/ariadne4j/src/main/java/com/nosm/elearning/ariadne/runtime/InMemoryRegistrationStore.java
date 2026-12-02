package com.nosm.elearning.ariadne.runtime;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-process enlistment store, the default in tests and the single-instance
 * deployment. Enlistments are lost on restart by design; see
 * {@link RegistrationStore} for how to add persistence.
 */
@Component
public class InMemoryRegistrationStore implements RegistrationStore {

    private final Map<String, Enlistment> enlisted = new ConcurrentHashMap<>();

    @Override
    public void enlist(String avatarKey, String avatarName) {
        enlisted.put(avatarKey, new Enlistment(avatarKey, avatarName, Instant.now()));
    }

    @Override
    public boolean isEnlisted(String avatarKey) {
        return enlisted.containsKey(avatarKey);
    }
}
