package com.nosm.elearning.ariadne.render;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * Wires the text-image renderer to the instance image store: cards are written
 * under {@code <ariadne.oar.dir>/images/text} and served straight back at
 * {@code /images/text/**}, alongside the scene thumbnails the instance already
 * keeps in that store.
 */
@Configuration
public class TextImageConfig implements WebMvcConfigurer {

    private final Path base;

    public TextImageConfig(@Value("${ariadne.oar.dir}") String imageRoot) {
        this.base = Path.of(imageRoot).toAbsolutePath().normalize();
    }

    @Bean
    public TextImageService textImageService() {
        return new TextImageService(base);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/images/text/**")
                .addResourceLocations("file:" + base.resolve("images/text") + "/");
    }
}
