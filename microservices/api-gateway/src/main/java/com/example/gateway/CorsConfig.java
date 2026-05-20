package com.example.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * CORS configuration for the API Gateway.
 *
 * <p>Permits cross-origin requests from the Angular frontend at
 * {@code http://localhost:4200}. All standard HTTP methods and headers are
 * allowed, and the {@code Authorization} response header is exposed so the
 * Angular {@code HttpInterceptor} can read it when needed.
 *
 * <p>Spring Cloud Gateway is reactive (Netty), so CORS must be configured via
 * {@link CorsWebFilter} rather than the servlet-based {@code WebMvcConfigurer}.
 *
 * <p>Requirements: 1.9, 12.3
 */
@Configuration
public class CorsConfig {

    /** The Angular development server origin. */
    private static final String ANGULAR_ORIGIN = "http://localhost:4200";

    /**
     * Registers a {@link CorsWebFilter} that applies the CORS policy to every
     * request passing through the gateway.
     *
     * <ul>
     *   <li>Allowed origin: {@code http://localhost:4200}</li>
     *   <li>Allowed methods: GET, POST, PUT, PATCH, DELETE, OPTIONS, HEAD</li>
     *   <li>Allowed headers: {@code *} (all headers, including {@code Authorization})</li>
     *   <li>Exposed headers: {@code Authorization}</li>
     *   <li>Allow credentials: {@code true}</li>
     *   <li>Max age: 3600 seconds (1 hour pre-flight cache)</li>
     * </ul>
     *
     * @return the configured {@link CorsWebFilter}
     */
    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration corsConfig = new CorsConfiguration();

        // Allow requests from the Angular frontend only
        corsConfig.setAllowedOrigins(List.of(ANGULAR_ORIGIN));

        // All standard HTTP methods
        corsConfig.setAllowedMethods(List.of(
                HttpMethod.GET.name(),
                HttpMethod.POST.name(),
                HttpMethod.PUT.name(),
                HttpMethod.PATCH.name(),
                HttpMethod.DELETE.name(),
                HttpMethod.OPTIONS.name(),
                HttpMethod.HEAD.name()
        ));

        // Allow all request headers (including Authorization, Content-Type, etc.)
        corsConfig.setAllowedHeaders(List.of(CorsConfiguration.ALL));

        // Expose Authorization so the Angular interceptor can read it from responses
        corsConfig.setExposedHeaders(List.of(HttpHeaders.AUTHORIZATION));

        // Allow cookies / credentials to be included in cross-origin requests
        corsConfig.setAllowCredentials(true);

        // Cache pre-flight response for 1 hour to reduce OPTIONS round-trips
        corsConfig.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Apply this CORS policy to every path handled by the gateway
        source.registerCorsConfiguration("/**", corsConfig);

        return new CorsWebFilter(source);
    }
}
