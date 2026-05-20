package com.example.gateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link RoleAuthFilter}.
 *
 * <p>Verifies that the filter correctly enforces role-based access control using
 * the {@code X-User-Role} header that {@link JwtAuthFilter} populates upstream.
 *
 * <p>Requirements: 13.1, 13.2, 13.3, 13.4
 */
@DisplayName("RoleAuthFilter")
class RoleAuthFilterTest {

    // -------------------------------------------------------------------------
    // USER-required route
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("USER role on a USER-required route: request is forwarded")
    void filter_userRoleOnUserRoute_forwardsRequest() {
        RoleAuthFilter filter = new RoleAuthFilter("USER");
        MockServerWebExchange exchange = exchangeWithRole("USER");
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        GatewayFilterChain chain = ex -> {
            chainCalled.set(true);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("ADMIN role on a USER-required route: request is forwarded (ADMIN satisfies USER)")
    void filter_adminRoleOnUserRoute_forwardsRequest() {
        RoleAuthFilter filter = new RoleAuthFilter("USER");
        MockServerWebExchange exchange = exchangeWithRole("ADMIN");
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        GatewayFilterChain chain = ex -> {
            chainCalled.set(true);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(chainCalled).isTrue();
    }

    // -------------------------------------------------------------------------
    // ADMIN-required route
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("ADMIN role on an ADMIN-required route: request is forwarded")
    void filter_adminRoleOnAdminRoute_forwardsRequest() {
        RoleAuthFilter filter = new RoleAuthFilter("ADMIN");
        MockServerWebExchange exchange = exchangeWithRole("ADMIN");
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        GatewayFilterChain chain = ex -> {
            chainCalled.set(true);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(chainCalled).isTrue();
    }

    @Test
    @DisplayName("USER role on an ADMIN-required route: filter returns HTTP 403")
    void filter_userRoleOnAdminRoute_returns403() {
        RoleAuthFilter filter = new RoleAuthFilter("ADMIN");
        MockServerWebExchange exchange = exchangeWithRole("USER");

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange.getResponse().getHeaders().getContentType())
                .hasToString("application/json");
    }

    // -------------------------------------------------------------------------
    // Missing or unknown role header → 403
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Missing X-User-Role header: filter returns HTTP 403")
    void filter_missingRoleHeader_returns403() {
        RoleAuthFilter filter = new RoleAuthFilter("USER");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products").build());

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("Unknown role value: filter returns HTTP 403")
    void filter_unknownRole_returns403() {
        RoleAuthFilter filter = new RoleAuthFilter("USER");
        MockServerWebExchange exchange = exchangeWithRole("SUPERUSER");

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // -------------------------------------------------------------------------
    // Integration scenario: JwtAuthFilter + RoleAuthFilter in sequence
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Valid token with USER role on ADMIN route: JwtAuthFilter passes, RoleAuthFilter returns 403")
    void filter_validTokenWrongRole_returns403() {
        // Simulate what JwtAuthFilter does: it has already validated the JWT and
        // set X-User-Role=USER on the request. RoleAuthFilter then rejects it.
        RoleAuthFilter roleFilter = new RoleAuthFilter("ADMIN");
        MockServerWebExchange exchange = exchangeWithRole("USER");

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(roleFilter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Builds a {@link MockServerWebExchange} with the given {@code X-User-Role} header,
     * simulating a request that has already passed through {@link JwtAuthFilter}.
     */
    private MockServerWebExchange exchangeWithRole(String role) {
        return MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header("X-User-Role", role)
                        .build());
    }

    /**
     * Returns a {@link GatewayFilterChain} that fails the test if invoked.
     */
    private GatewayFilterChain chainThatShouldNotBeCalled() {
        return exchange -> {
            throw new AssertionError("Filter chain should not have been called — request should have been rejected");
        };
    }
}
