package com.spectrix.spectrix.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configures CORS for a separate operator dashboard and initializes storage
 * directories on startup.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final VisionNProperties properties;

    public WebConfig(VisionNProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = properties.getCorsOrigins().toArray(String[]::new);
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }

    @Bean
    public ApplicationRunner ensureStorageDirectories() {
        return args -> {
            Files.createDirectories(Path.of(properties.getStorage().getUploadsDir()));
            Files.createDirectories(Path.of(properties.getStorage().getClipsDir()));
            Files.createDirectories(Path.of(properties.getStorage().getEventsDir()));
            Files.createDirectories(Path.of("models"));
        };
    }
}
