package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.runtime.NodeLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The authoring slice's beans. Selects the {@link MapStore} implementation from
 * the {@code ariadne.store} property: {@code inmemory} (the default, and the
 * only one tests use) or {@code mongo}, which builds a {@link MongoMapStore}
 * against {@code ariadne.mongo.uri}. It also wires the runtime read side —
 * {@link AriadneNodeLibrary} over that store — as the {@link NodeLibrary} bean
 * the runtime controllers consult. The slice-1 {@code JsonNodeLibrary} stays in
 * the tree as a JSON adapter, but it is no longer the runtime bean.
 */
@Configuration
public class StoreConfiguration {

    @Bean
    public MapStore mapStore(@Value("${ariadne.store:inmemory}") String kind,
                             @Value("${ariadne.mongo.uri:mongodb://127.0.0.1:27017/ariadne}") String mongoUri) {
        if ("inmemory".equals(kind)) {
            return new InMemoryMapStore();
        }
        if ("mongo".equals(kind)) {
            return new MongoMapStore(mongoUri);
        }
        throw new IllegalStateException("unsupported store: " + kind);
    }

    @Bean
    public NodeLibrary nodeLibrary(MapStore store) {
        return new AriadneNodeLibrary(store, new SessionCounters());
    }
}
