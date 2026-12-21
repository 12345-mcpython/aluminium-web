package com.laosun.web.capture;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Serves the bundled battle captures (and their engine-reconciliation reports) from
 * {@code classpath:/captures/} at {@code /captures/**}.
 *
 * <p>Spring Boot's default static locations only cover {@code /static}, {@code /public},
 * {@code /resources} and {@code /META-INF/resources}; the capture files deliberately sit in their
 * own folder so a Vite build of the UI (which empties {@code static}) cannot delete them.
 */
@Configuration
public class CaptureResourceConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/captures/**")
                .addResourceLocations("classpath:/captures/");
    }
}
