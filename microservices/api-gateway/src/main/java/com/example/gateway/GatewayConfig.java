package com.example.gateway;

import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/**
 * Spring Cloud Gateway route configuration.
 *
 * <p>Defines all routes from the API Gateway to downstream microservices, applying
 * {@link JwtAuthFilter} and {@link RoleAuthFilter} in the correct order per route.
 *
 * <p>Route evaluation order matters: Spring Cloud Gateway evaluates routes in the order
 * they are declared. More-specific predicates (e.g. exact path + method) are declared
 * before broader catch-all predicates for the same path prefix to avoid shadowing.
 *
 * <h2>Route table</h2>
 * <pre>
 * POST  /api/auth/login      → auth-service:8081    (public — no auth)
 * POST  /api/auth/register   → auth-service:8081    (public — no auth)
 * /**  /api/auth/**          → auth-service:8081    (JWT required, USER role)
 *
 * GET   /api/products/**     → product-service:8082 (JWT required, USER role)
 * POST  /api/products        → product-service:8082 (JWT required, ADMIN role)
 * PUT   /api/products/**     → product-service:8082 (JWT required, ADMIN role)
 * PATCH /api/products/**     → product-service:8082 (JWT required, ADMIN role)
 *
 * POST  /api/inventory/purchase   → inventory-service:8083 (JWT required, ADMIN role)
 * GET   /api/inventory/purchases  → inventory-service:8083 (JWT required, ADMIN role)
 *
 * POST  /api/orders               → order-service:8084 (JWT required, USER role)
 * GET   /api/orders/my-orders     → order-service:8084 (JWT required, USER role)
 * GET   /api/orders               → order-service:8084 (JWT required, USER role — ownership enforced downstream)
 * GET   /api/orders/{id}          → order-service:8084 (JWT required, USER role — ownership enforced downstream)
 * </pre>
 *
 * <p>Requirements: 1.1, 1.2, 1.3, 1.4, 1.8, 13.1, 13.2, 13.3
 */
@Configuration
@RequiredArgsConstructor
public class GatewayConfig {

    // Downstream service base URLs — resolved via Docker Compose internal DNS.
    private static final String AUTH_SERVICE_URL      = "http://auth-service:8081";
    private static final String PRODUCT_SERVICE_URL   = "http://product-service:8082";
    private static final String INVENTORY_SERVICE_URL = "http://inventory-service:8083";
    private static final String ORDER_SERVICE_URL     = "http://order-service:8084";

    private final JwtAuthFilter jwtAuthFilter;

    /**
     * Builds the complete {@link RouteLocator} with all gateway routes.
     *
     * <p>Filter application order per route:
     * <ol>
     *   <li>{@link JwtAuthFilter} — validates the JWT and populates {@code X-User-Id} /
     *       {@code X-User-Role} headers (or returns 401).</li>
     *   <li>{@link RoleAuthFilter} — checks {@code X-User-Role} against the route's
     *       required role (or returns 403).</li>
     * </ol>
     *
     * @param builder the {@link RouteLocatorBuilder} provided by Spring Cloud Gateway
     * @return the configured {@link RouteLocator}
     */
    @Bean
    public RouteLocator routeLocator(RouteLocatorBuilder builder) {
        return builder.routes()

                // ----------------------------------------------------------------
                // AUTH SERVICE — public routes (no JWT required)
                // Requirements: 1.1, 1.8
                // ----------------------------------------------------------------

                // POST /api/auth/login — public, no authentication
                .route("auth-login", r -> r
                        .path("/api/auth/login")
                        .and().method(HttpMethod.POST)
                        .uri(AUTH_SERVICE_URL))

                // POST /api/auth/register — public, no authentication
                .route("auth-register", r -> r
                        .path("/api/auth/register")
                        .and().method(HttpMethod.POST)
                        .uri(AUTH_SERVICE_URL))

                // ----------------------------------------------------------------
                // AUTH SERVICE — authenticated routes (USER role required)
                // Requirements: 1.1
                // ----------------------------------------------------------------

                // /api/auth/** — all other auth endpoints require a valid JWT + USER role
                // (e.g. POST /api/auth/change-password, POST /api/auth/forgot-password,
                //        POST /api/auth/reset-password)
                .route("auth-service", r -> r
                        .path("/api/auth/**")
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(AUTH_SERVICE_URL))

                // ----------------------------------------------------------------
                // PRODUCT SERVICE — read routes (USER role required)
                // Requirements: 1.2
                // ----------------------------------------------------------------

                // GET /api/products/** — product reads are accessible to all authenticated users
                .route("product-read", r -> r
                        .path("/api/products/**")
                        .and().method(HttpMethod.GET)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(PRODUCT_SERVICE_URL))

                // ----------------------------------------------------------------
                // PRODUCT SERVICE — write routes (ADMIN role required)
                // Requirements: 1.2, 13.1
                // ----------------------------------------------------------------

                // POST /api/products — create product (ADMIN only)
                .route("product-create", r -> r
                        .path("/api/products")
                        .and().method(HttpMethod.POST)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("ADMIN")))
                        .uri(PRODUCT_SERVICE_URL))

                // PUT /api/products/** — update product (ADMIN only)
                .route("product-update", r -> r
                        .path("/api/products/**")
                        .and().method(HttpMethod.PUT)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("ADMIN")))
                        .uri(PRODUCT_SERVICE_URL))

                // PATCH /api/products/**/toggle-active — toggle active flag (ADMIN only)
                .route("product-toggle-active", r -> r
                        .path("/api/products/**")
                        .and().method(HttpMethod.PATCH)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("ADMIN")))
                        .uri(PRODUCT_SERVICE_URL))

                // ----------------------------------------------------------------
                // INVENTORY SERVICE — all routes (ADMIN role required)
                // Requirements: 1.3, 13.1
                // ----------------------------------------------------------------

                // POST /api/inventory/purchase — record a stock purchase (ADMIN only)
                .route("inventory-purchase", r -> r
                        .path("/api/inventory/purchase")
                        .and().method(HttpMethod.POST)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("ADMIN")))
                        .uri(INVENTORY_SERVICE_URL))

                // GET /api/inventory/purchases — list purchase history (ADMIN only)
                .route("inventory-purchases", r -> r
                        .path("/api/inventory/purchases")
                        .and().method(HttpMethod.GET)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("ADMIN")))
                        .uri(INVENTORY_SERVICE_URL))

                // ----------------------------------------------------------------
                // ORDER SERVICE — user routes (USER role required)
                // Requirements: 1.4, 13.2
                // ----------------------------------------------------------------

                // POST /api/orders — place a new order (USER role)
                .route("order-create", r -> r
                        .path("/api/orders")
                        .and().method(HttpMethod.POST)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(ORDER_SERVICE_URL))

                // GET /api/orders/my-orders — list own orders (USER role)
                // Must be declared before the broader GET /api/orders route to avoid shadowing.
                .route("order-my-orders", r -> r
                        .path("/api/orders/my-orders")
                        .and().method(HttpMethod.GET)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(ORDER_SERVICE_URL))

                // ----------------------------------------------------------------
                // ORDER SERVICE — admin/owner routes (USER role minimum;
                // ownership and ADMIN-only enforcement is done inside order-service)
                // Requirements: 1.4, 13.3
                // ----------------------------------------------------------------

                // GET /api/orders — list all orders (ADMIN enforced downstream)
                // Declared after /api/orders/my-orders to avoid shadowing that route.
                .route("order-list-all", r -> r
                        .path("/api/orders")
                        .and().method(HttpMethod.GET)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(ORDER_SERVICE_URL))

                // GET /api/orders/{id} — get order by ID (ownership enforced downstream)
                .route("order-get-by-id", r -> r
                        .path("/api/orders/{id}")
                        .and().method(HttpMethod.GET)
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .filter(new RoleAuthFilter("USER")))
                        .uri(ORDER_SERVICE_URL))

                .build();
    }
}
