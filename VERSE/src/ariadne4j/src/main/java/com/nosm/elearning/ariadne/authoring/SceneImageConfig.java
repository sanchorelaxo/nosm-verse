package com.nosm.elearning.ariadne.authoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * Serves the scene preview thumbnails. Each archive's preview lives in the
 * {@code images/} subdir of the scene folder; the editor renders them at
 * {@code /scene-images/<basename>.jpg}.
 */
@Configuration
public class SceneImageConfig implements WebMvcConfigurer {

    private final String imagesDir;

    public SceneImageConfig(@Value("${ariadne.oar.dir}") String oarDir) {
        this.imagesDir = Path.of(oarDir).resolve("images").toAbsolutePath().toString();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/scene-images/**")
                .addResourceLocations("file:" + imagesDir + "/");
    }
}
