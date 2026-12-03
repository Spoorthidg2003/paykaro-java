package com.paykaro.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.LinkedHashSet;
import java.util.Set;

@Configuration
class CorsConfig implements WebMvcConfigurer {

    @Value("${paykaro.allowed-origins:*}")
    private String allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(parseOrigins(allowedOrigins))
                .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "X-Client-Id")
                .maxAge(86400);
    }

    private static String[] parseOrigins(String raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String o : raw.split(",")) {
            String t = o.trim();
            while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
            if (!t.isEmpty()) out.add(t);
        }
        if (out.isEmpty()) out.add("*");
        return out.toArray(String[]::new);
    }
}
