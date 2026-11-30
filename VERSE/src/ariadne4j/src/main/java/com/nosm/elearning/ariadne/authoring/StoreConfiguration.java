package com.nosm.elearning.ariadne.authoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selects the {@link MapStore} implementation from the {@code ariadne.store}
 * property. Only {@code inmemory} is supported today; a later task adds the
 * {@code mongo} branch.
 */
@Configuration
public class StoreConfiguration {

    @Bean
    public MapStore mapStore(@Value("${ariadne.store:inmemory}") String kind) {
        if ("inmemory".equals(kind)) {
            return new InMemoryMapStore();
        }
        throw new IllegalStateException("unsupported store: " + kind);
    }
}
