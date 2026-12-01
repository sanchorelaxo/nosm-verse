package com.nosm.elearning.ariadne.authoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

/**
 * The shipped default store decides where authored maps actually live, so it is
 * a contract, not an accident: a plain {@code java -jar} must read the store
 * that holds the data (Mongo), never start from an empty in-memory map that
 * makes every existing map disappear from the editor. Tests pin
 * {@code ariadne.store=inmemory} for themselves; this test guards the runtime
 * default that ships.
 */
class StoreDefaultContractTest {

    @Test
    void the_shipped_default_store_is_mongo() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        Object declared = sources.get(0).getProperty("ariadne.store");
        assertThat(declared).isNotNull();

        // An empty environment is "ARIADNE_STORE is not set": Spring then falls
        // back to the default inside the placeholder expression itself.
        MockEnvironment unset = new MockEnvironment();
        String resolved = unset.resolvePlaceholders(declared.toString());

        assertThat(resolved).isEqualTo("mongo");
    }
}
