package com.nosm.elearning.ariadne.settings;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;
import java.util.Map;

@Configuration
public class SettingsConfiguration {

    @Bean
    public SettingsStore settingsStore(@Value("${ariadne.settings.file}") String path,
                                       @Value("${ariadne.assets.dir:}") String assetsDir) {
        return new JsonFileSettingsStore(Path.of(path), Map.of("assetsDir", assetsDir));
    }
}
