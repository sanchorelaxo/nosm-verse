package com.nosm.elearning.ariadne.authoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * Serves the bundle preview thumbnails. Each inventory archive's preview lives
 * in the {@code images/} subdir of the bundle folder; the editor renders them at
 * {@code /bundle-images/<basename>.jpg}. Twin of {@link SceneImageConfig}.
 */
@Configuration
public class BundleImageConfig implements WebMvcConfigurer {

    private final String imagesDir;

    public BundleImageConfig(@Value("${ariadne.iars.dir}") String iarDir) {
        this.imagesDir = Path.of(iarDir).resolve("images").toAbsolutePath().toString();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/bundle-images/**")
                .addResourceLocations("file:" + imagesDir + "/");
    }
}
