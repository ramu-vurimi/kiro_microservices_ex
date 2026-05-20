package com.example.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link JwtAuthFilter}.
 *
 * <p>Verifies that the filter correctly:
 * <ul>
 *   <li>Populates {@code X-User-Id} and {@code X-User-Role} headers on a valid token.</li>
 *   <li>Strips the {@code Authorization} header before forwarding.</li>
 *   <li>Returns HTTP 401 for expired tokens.</li>
 *   <li>Returns HTTP 401 when the {@code Authorization} header is absent.</li>
 *   <li>Returns HTTP 401 for malformed tokens.</li>
 * </ul>
 *
 * <p>Requirements: 1.5, 1.6, 1.7
 */
@DisplayName("JwtAuthFilter")
class JwtAuthFilterTest {

    private static final String TEST_SECRET = "test-secret-key-that-is-long-enough-for-hmac-sha256";

    private JwtUtil jwtUtil;
    private JwtAuthFilter filter;
    private SecretKey signingKey;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil(TEST_SECRET);
        filter = new JwtAuthFilter(jwtUtil);
        signingKey = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    }

    // -------------------------------------------------------------------------
    // Valid token — headers populated, Authorization stripped
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Valid token: X-User-Id and X-User-Role headers are populated on the forwarded request")
    void filter_validToken_populatesIdentityHeaders() {
        String userId = UUID.randomUUID().toString();
        String role = "USER";
        String token = buildToken(userId, role, futureExpiry());

        // Capture the mutated exchange via the ServerWebExchange interface —
        // exchange.mutate().build() returns a decorator, not MockServerWebExchange.
        AtomicReference<ServerWebExchange> capturedExchange = new AtomicReference<>();

        GatewayFilterChain chain = exchange -> {
            capturedExchange.set(exchange);
            return Mono.empty();
        };

        MockServerWebExchange exchange = exchangeWithBearer(token);

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        ServerWebExchange forwarded = capturedExchange.get();
        assertThat(forwarded).isNotNull();
        assertThat(forwarded.getRequest().getHeaders().getFirst("X-User-Id")).isEqualTo(userId);
        assertThat(forwarded.getRequest().getHeaders().getFirst("X-User-Role")).isEqualTo(role);
    }

    @Test
    @DisplayName("Valid token: Authorization header is removed from the forwarded request")
    void filter_validToken_removesAuthorizationHeader() {
        String token = buildToken(UUID.randomUUID().toString(), "ADMIN", futureExpiry());

        AtomicReference<ServerWebExchange> capturedExchange = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            capturedExchange.set(exchange);
            return Mono.empty();
        };

        MockServerWebExchange exchange = exchangeWithBearer(token);

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        ServerWebExchange forwarded = capturedExchange.get();
        assertThat(forwarded).isNotNull();
        assertThat(forwarded.getRequest().getHeaders().containsKey(HttpHeaders.AUTHORIZATION)).isFalse();
    }

    @Test
    @DisplayName("Valid ADMIN token: X-User-Role header is set to ADMIN")
    void filter_validAdminToken_setsAdminRole() {
        String userId = UUID.randomUUID().toString();
        String token = buildToken(userId, "ADMIN", futureExpiry());

        AtomicReference<ServerWebExchange> capturedExchange = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            capturedExchange.set(exchange);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchangeWithBearer(token), chain))
                .verifyComplete();

        assertThat(capturedExchange.get().getRequest().getHeaders().getFirst("X-User-Role"))
                .isEqualTo("ADMIN");
    }

    // -------------------------------------------------------------------------
    // Expired token → 401
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Expired token: filter returns HTTP 401 without forwarding the request")
    void filter_expiredToken_returns401() {
        String token = buildToken("user-1", "USER", pastExpiry());

        GatewayFilterChain chain = chainThatShouldNotBeCalled();
        MockServerWebExchange exchange = exchangeWithBearer(token);

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getHeaders().getContentType())
                .hasToString("application/json");
    }

    // -------------------------------------------------------------------------
    // Missing Authorization header → 401
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Missing Authorization header: filter returns HTTP 401")
    void filter_missingAuthorizationHeader_returns401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products").build());

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Non-Bearer Authorization header: filter returns HTTP 401")
    void filter_nonBearerAuthorizationHeader_returns401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz")
                        .build());

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // -------------------------------------------------------------------------
    // Malformed token → 401
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Malformed token string: filter returns HTTP 401")
    void filter_malformedToken_returns401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not.a.real.jwt")
                        .build());

        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Token signed with wrong secret: filter returns HTTP 401")
    void filter_wrongSecretToken_returns401() {
        SecretKey wrongKey = Keys.hmacShaKeyFor(
                "wrong-secret-key-that-is-long-enough-for-hmac".getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("user-1")
                .claim("role", "USER")
                .expiration(futureExpiry())
                .signWith(wrongKey)
                .compact();

        MockServerWebExchange exchange = exchangeWithBearer(token);
        GatewayFilterChain chain = chainThatShouldNotBeCalled();

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Builds a {@link MockServerWebExchange} with an {@code Authorization: Bearer <token>} header.
     */
    private MockServerWebExchange exchangeWithBearer(String token) {
        return MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
    }

    /**
     * Returns a {@link GatewayFilterChain} that fails the test if it is ever invoked.
     * Used to assert that the filter short-circuits and does not forward the request.
     */
    private GatewayFilterChain chainThatShouldNotBeCalled() {
        return exchange -> {
            throw new AssertionError("Filter chain should not have been called — request should have been rejected");
        };
    }

    private String buildToken(String userId, String role, Date expiry) {
        return Jwts.builder()
                .subject(userId)
                .claim("role", role)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    private Date futureExpiry() {
        return new Date(System.currentTimeMillis() + 3_600_000L);
    }

    private Date pastExpiry() {
        return new Date(System.currentTimeMillis() - 3_600_000L);
    }
}
