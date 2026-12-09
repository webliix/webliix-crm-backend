package com.webliix.security.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class CorsConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOriginPatterns(List.of(
                "https://veytable.webliix.com",
                "http://veytable.webliix.com",
                "https://login.webliix.com",
                "http://login.webliix.com",
                "https://login.webliix.in",
                "http://login.webliix.in",
                "https://admin.webliix.com",
                "http://admin.webliix.com",
                "https://admin.webliix.in",
                "http://admin.webliix.in",
                "https://webliix-admin.netlify.app",
                "http://webliix-admin.netlify.app",
                "https://*.netlify.app",
                "https://webliix.com",
                "https://www.webliix.com",
                "https://webliix.in",
                "https://www.webliix.in",
                "https://*.webliix.com",
                "https://*.webliix.in",
                "https://webliix-crm-backend.onrender.com",
                "https://*.onrender.com",
                "http://localhost:5174",
                "http://127.0.0.1:5174",
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "http://localhost:3000",
                "http://127.0.0.1:3000",
                "http://localhost:8080",
                "http://localhost:8082",
                "http://localhost:*",
                "http://127.0.0.1:*"
        ));

        configuration.setAllowedMethods(List.of(
                "GET",
                "POST",
                "PUT",
                "DELETE",
                "PATCH",
                "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);

        return source;
    }
}