package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one integration test that talks to a real MongoDB, behind the
 * {@code MongoMapStore}. It is skipped unless {@code ARIADNE_MONGO_TEST=true},
 * so the default suite never opens a socket: run it by hand against a live
 * server with {@code ARIADNE_MONGO_TEST=true mvn -B -o -Dtest=MongoMapStoreIT
 * test}. The store is selected the same way the running application selects it
 * ({@code ariadne.store=mongo}), against a throwaway database so the manual run
 * never disturbs an author's data.
 */
@SpringBootTest(properties = {"ariadne.store=mongo", "ariadne.mongo.uri=mongodb://127.0.0.1:27017/ariadne_test"})
@EnabledIfEnvironmentVariable(named = "ARIADNE_MONGO_TEST", matches = "true")
class MongoMapStoreIT {

    @Autowired MapStore store;

    @Test void a_map_created_published_and_read_survives_a_round_trip() {
        AuthoringMap m = store.createMap("Round trip " + System.nanoTime(), "", "ada@nosm.ca");
        store.publish(m.slug());
        assertThat(store.published(m.slug(), m.revision() + 1)).isPresent();
    }
}
