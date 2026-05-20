package com.example.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * Reactive {@link GatewayFilter} that enforces role-based access control on a route.
 *
 * <p>This filter is applied <em>after</em> {@link JwtAuthFilter}, which is responsible
 * for validating the JWT and populating the {@code X-User-Role} header. By the time
 * this filter runs, the role is already trusted.
 *
 * <p>Role hierarchy (least to most privileged):
 * <pre>
 *   USER  &lt;  ADMIN
 * </pre>
 * A route configured with {@code requiredRole = "USER"} accepts both USER and ADMIN
 * callers. A route configured with {@code requiredRole = "ADMIN"} accepts only ADMIN.
 *
 * <p>If the {@code X-User-Role} header is absent or the caller's role is insufficient,
 * the filter short-circuits the chain and returns HTTP 403 with body
 * {@code {"error":"Forbidden"}}.
 *
 * <p>Requirements: 13.1, 13.2, 13.3, 13.4
 */
@Slf4j
public class RoleAuthFilter implements GatewayFilter {

    private static final String X_USER_ROLE_HEADER = "X-User-Role";
    private static final String FORBIDDEN_BODY = "{\"error\":\"Forbidden\"}";

    /**
     * The minimum role required to access the route this filter is attached to.
     * Accepted values: {@code "USER"} or {@code "ADMIN"}.
     */
    private final String requiredRole;

    /**
     * Constructs a {@code RoleAuthFilter} for the given required role.
     *
     * @param requiredRole the minimum role a caller must hold; either {@code "USER"}
     *                     or {@code "ADMIN"}
     */
    public RoleAuthFilter(String requiredRole) {
        this.requiredRole = requiredRole;
    }

    /**
     * Checks the {@code X-User-Role} header against the required role and either
     * allows the request to proceed or returns HTTP 403.
     *
     * @param exchange the current server exchange
     * @param chain    the remaining filter chain
     * @return a {@link Mono} that completes when the exchange is handled
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String callerRole = exchange.getRequest().getHeaders().getFirst(X_USER_ROLE_HEADER);

        if (!hasRequiredRole(callerRole)) {
            log.debug("Access denied — callerRole={}, requiredRole={}, path={}",
                    callerRole, requiredRole, exchange.getRequest().getPath());
            return forbidden(exchange);
        }

        log.debug("Role check passed — callerRole={}, requiredRole={}, path={}",
                callerRole, requiredRole, exchange.getRequest().getPath());
        return chain.filter(exchange);
    }

    /**
     * Determines whether the caller's role satisfies the required role.
     *
     * <p>Role hierarchy: ADMIN satisfies any requirement; USER satisfies only USER.
     * A {@code null} or unrecognised role never satisfies any requirement.
     *
     * @param callerRole the role extracted from the {@code X-User-Role} header,
     *                   or {@code null} if the header is absent
     * @return {@code true} if the caller is authorised, {@code false} otherwise
     */
    private boolean hasRequiredRole(String callerRole) {
        if (callerRole == null) {
            return false;
        }
        // ADMIN satisfies every role requirement.
        if ("ADMIN".equals(callerRole)) {
            return true;
        }
        // USER satisfies only a USER requirement.
        if ("USER".equals(callerRole)) {
            return "USER".equals(requiredRole);
        }
        // Unknown role — deny.
        return false;
    }

    /**
     * Writes an HTTP 403 response with a JSON error body and terminates the exchange.
     *
     * @param exchange the current server exchange
     * @return a {@link Mono} that completes after writing the response
     */
    private Mono<Void> forbidden(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        byte[] bytes = FORBIDDEN_BODY.getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
