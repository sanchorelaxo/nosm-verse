package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.runtime.NodeLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The authoring slice's beans. Selects the {@link MapStore} implementation from
 * the {@code ariadne.store} property (only {@code inmemory} is supported today;
 * a later task adds the {@code mongo} branch), and wires the runtime read side —
 * {@link AriadneNodeLibrary} over that store — as the {@link NodeLibrary} bean
 * the runtime controllers consult. The slice-1 {@code JsonNodeLibrary} stays in
 * the tree as a JSON adapter, but it is no longer the runtime bean.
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

    @Bean
    public NodeLibrary nodeLibrary(MapStore store) {
        return new AriadneNodeLibrary(store, new SessionCounters());
    }
}
