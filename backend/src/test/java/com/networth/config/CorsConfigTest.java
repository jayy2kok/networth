package com.networth.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

class CorsConfigTest {

    @Test
    void configuredOriginsAreAllowed() {
        CorsConfiguration config =
                config("http://localhost:5050, https://app.example.com");

        assertEquals("http://localhost:5050", config.checkOrigin("http://localhost:5050"));
        assertEquals("https://app.example.com", config.checkOrigin("https://app.example.com"));
    }

    @Test
    void unconfiguredOriginIsRejected() {
        CorsConfiguration config = config("http://localhost:5050");

        assertNull(config.checkOrigin("https://evil.example.com"));
        assertNull(config.checkOrigin(null));
    }

    @Test
    void blankEntriesAreStripped() {
        CorsConfiguration config = config(" , http://localhost:5050 , ");

        assertEquals(List.of("http://localhost:5050"), config.getAllowedOrigins());
        assertEquals("http://localhost:5050", config.checkOrigin("http://localhost:5050"));
    }

    @Test
    void methodsHeadersAndCredentialsMatchPolicy() {
        CorsConfiguration config = config("http://localhost:5050");

        assertEquals(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"),
                config.getAllowedMethods());
        assertEquals(List.of("Authorization", "Content-Type", "Accept"),
                config.getAllowedHeaders());
        assertFalse(config.getAllowCredentials());
    }

    @Test
    void sourceMatchesApiPaths() {
        CorsConfigurationSource source = new CorsConfig().corsConfigurationSource("http://localhost:5050");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");

        CorsConfiguration matched = source.getCorsConfiguration(request);
        assertNotNull(matched);
    }

    private static CorsConfiguration config(String origins) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        CorsConfiguration config = new CorsConfig()
                .corsConfigurationSource(origins)
                .getCorsConfiguration(request);
        assertNotNull(config);
        return config;
    }
}