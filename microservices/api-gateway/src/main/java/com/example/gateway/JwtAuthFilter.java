package com.example.gateway;

import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * Reactive {@link GatewayFilter} that validates the {@code Authorization: Bearer <token>}
 * header on every request that passes through it.
 *
 * <p>On a valid token the filter:
 * <ol>
 *   <li>Removes the {@code Authorization} header from the forwarded request (downstream
 *       services must not perform their own JWT validation — Requirement 13.5).</li>
 *   <li>Adds {@code X-User-Id} and {@code X-User-Role} headers populated from the
 *       token claims so that downstream services can identify the caller.</li>
 *   <li>Passes the mutated request to the next filter in the chain.</li>
 * </ol>
 *
 * <p>On a missing, malformed, or expired token the filter short-circuits the chain and
 * returns HTTP 401 with body {@code {"error":"Unauthorized"}}.
 *
 * <p>Requirements: 1.5, 1.6, 1.7
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter implements GatewayFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String UNAUTHORIZED_BODY = "{\"error\":\"Unauthorized\"}";

    private final JwtUtil jwtUtil;

    /**
     * Filters the incoming request by validating the JWT and mutating headers.
     *
     * @param exchange the current server exchange
     * @param chain    the remaining filter chain
     * @return a {@link Mono} that completes when the exchange is handled
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        // Reject immediately if the Authorization header is absent or not a Bearer token.
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            log.debug("Missing or non-Bearer Authorization header on {}", exchange.getRequest().getPath());
            return unauthorized(exchange);
        }

        String token = authHeader.substring(BEARER_PREFIX.length());

        String userId;
        String role;
        try {
            userId = jwtUtil.extractUserId(token);
            role   = jwtUtil.extractRole(token);
        } catch (JwtException | IllegalArgumentException e) {
            // Covers malformed tokens, invalid signatures, and expired tokens.
            log.debug("JWT validation failed for {}: {}", exchange.getRequest().getPath(), e.getMessage());
            return unauthorized(exchange);
        }

        // Build a mutated request: strip Authorization, add identity headers.
        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(HttpHeaders.AUTHORIZATION);
                    headers.set("X-User-Id",   userId);
                    headers.set("X-User-Role", role);
                })
                .build();

        log.debug("JWT validated — userId={}, role={}, path={}",
                userId, role, exchange.getRequest().getPath());

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    /**
     * Writes an HTTP 401 response with a JSON error body and terminates the exchange.
     *
     * @param exchange the current server exchange
     * @return a {@link Mono} that completes after writing the response
     */
    private Mono<Void> unauthorized(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        byte[] bytes = UNAUTHORIZED_BODY.getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
