package com.nosm.elearning.ariadne.authoring;

import com.nosm.elearning.ariadne.render.TextImageService;
import com.nosm.elearning.ariadne.runtime.NodeLibrary;
import com.nosm.elearning.ariadne.settings.SettingsStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The authoring slice's beans. Selects the {@link MapStore} implementation from
 * the {@code ariadne.store} property: {@code mongo} (the default, because that
 * is where authored maps live) or {@code inmemory}, which exists for tests and
 * for a throwaway instance that must not touch real data. The mongo branch
 * builds a {@link MongoMapStore} against {@code ariadne.mongo.uri}. It also
 * wires the runtime read side — {@link AriadneNodeLibrary} over that store — as
 * the {@link NodeLibrary} bean the runtime controllers consult. The slice-1
 * {@code JsonNodeLibrary} stays in the tree as a JSON adapter, but it is no
 * longer the runtime bean.
 */
@Configuration
public class StoreConfiguration {

    @Bean
    public MapStore mapStore(@Value("${ariadne.store:mongo}") String kind,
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
    public NodeLibrary nodeLibrary(MapStore store, TextImageService images) {
        return new AriadneNodeLibrary(store, new SessionCounters(), images);
    }

    /**
     * Draws the text cards a publish produces. It takes the same store the
     * publish wrote to and the same image service the runtime read side serves
     * from, so a card is always found at the url the node XML advertises.
     */
    @Bean
    public TextImagePublisher textImagePublisher(MapStore store, SettingsStore settings,
                                                 TextImageService images) {
        return new TextImagePublisher(store, settings, images);
    }
}
