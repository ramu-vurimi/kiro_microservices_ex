# Implementation Plan: Microservices Kafka Migration

## Overview

Migrate the Shop Inventory Management monolith (`backend/`) to a choreography-based microservices architecture under `microservices/`. The build order follows dependency direction: shared library first, then gateway, then services, then infrastructure. Each service is a self-contained Spring Boot 3.2 / Java 17 Maven module with its own H2 database. All asynchronous communication uses Apache Kafka. The Angular frontend is updated only to point at the gateway on port 8080.

Property-based tests use **jqwik 1.8.4** (already in the monolith). Each property test references the design document property number and the requirements clause it validates.

---

## Tasks

- [x] 1. Create `microservices/` Maven multi-module parent and `shared/events` library
  - [x] 1.1 Create `microservices/pom.xml` as the parent POM
    - Set `<packaging>pom</packaging>`, `groupId=com.example`, `version=1.0.0`
    - Declare `<modules>`: `shared/events`, `api-gateway`, `auth-service`, `product-service`, `inventory-service`, `order-service`, `notification-service`
    - Add `<dependencyManagement>` pinning: Spring Boot 3.2.0 BOM, Spring Cloud 2023.0.0 BOM, jjwt 0.12.3, jqwik 1.8.4, lombok, spring-kafka-test
    - Add `<pluginManagement>` for `spring-boot-maven-plugin` and `maven-compiler-plugin` (Java 17, lombok annotation processor)
    - _Requirements: 11.1_

  - [x] 1.2 Create `microservices/shared/events/pom.xml`
    - Parent = microservices parent; `<packaging>jar</packaging>`; no `spring-boot-maven-plugin`
    - Dependencies: `jackson-databind`, `lombok`
    - _Requirements: 9.11_

  - [x] 1.3 Implement all Kafka event POJOs in `com.example.events`
    - Create `KafkaEvent<T>` with fields: `eventId` (UUID), `eventType` (String), `occurredAt` (Instant), `payload` (T)
    - Create payload classes: `OrderCreatedPayload` (`orderId`, `userId`, `items: List<OrderItem>`), `OrderItem` (`productId`, `quantity`)
    - Create `StockReservedPayload` (`orderId`, `items: List<ReservedItem>`), `ReservedItem` (`productId`, `reservedQuantity`)
    - Create `StockReservationFailedPayload` (`orderId`, `reason`)
    - Create `OrderConfirmedPayload` (`orderId`, `userId`)
    - Create `OrderFailedPayload` (`orderId`, `userId`, `reason`)
    - Create `StockPurchasedPayload` (`productId`, `sku`, `quantityAdded`, `newStockQuantity`)
    - Create `StockLowPayload` (`productId`, `sku`, `currentStockQuantity`)
    - All classes use Lombok `@Data @NoArgsConstructor @AllArgsConstructor`; Jackson annotations for Instant serialisation (`@JsonSerialize`/`@JsonDeserialize` with `InstantSerializer`/`InstantDeserializer`)
    - _Requirements: 9.1, 9.2, 9.3, 9.4, 9.5, 9.6, 9.7, 9.8, 9.9, 9.10, 9.11_

  - [x]* 1.4 Write property test for event serialisation round-trip (Property 1)
    - File: `shared/events/src/test/java/com/example/events/EventSerializationPropertyTest.java`
    - Use jqwik `@Property(tries = 100)` with `@ForAll` generators for each payload type
    - For each payload type, generate a `KafkaEvent<T>`, serialise to JSON with `ObjectMapper`, deserialise back, assert `equals` the original
    - Comment: `// Feature: microservices-kafka-migration, Property 1: Event serialisation round-trip`
    - **Property 1: Event serialisation round-trip**
    - **Validates: Requirements 9.2, 9.3, 9.12**

  - [x] 1.5 Checkpoint — build shared library
    - Run `mvn clean install -pl shared/events` from `microservices/`; ensure it compiles and all tests pass
    - _Requirements: 9.11_


- [ ] 2. Implement `api-gateway`
  - [x] 2.1 Create `microservices/api-gateway/pom.xml`
    - Parent = microservices parent; dependencies: `spring-cloud-starter-gateway`, `spring-boot-starter-security`, `jjwt-api`, `jjwt-impl`, `jjwt-jackson`, `lombok`
    - No `spring-boot-starter-web` (gateway is reactive)
    - _Requirements: 1.9_

  - [x] 2.2 Create `GatewayApplication.java` main class and `application.yml`
    - Main class in `com.example.gateway`; `@SpringBootApplication`
    - `application.yml`: `server.port=8080`, `jwt.secret` (from env `JWT_SECRET`), `jwt.expiration=86400000`
    - _Requirements: 1.9_

  - [x] 2.3 Implement `JwtUtil` for stateless JWT parsing
    - Parse claims from a Bearer token using HMAC-SHA256 and the configured secret
    - Expose `extractUserId(token)`, `extractRole(token)`, `isTokenExpired(token)`
    - _Requirements: 1.5, 1.6, 1.7_

  - [x] 2.4 Implement `JwtAuthFilter` (reactive `GatewayFilter`)
    - Extract `Authorization: Bearer <token>` header; call `JwtUtil` to validate
    - On success: mutate request to add `X-User-Id` and `X-User-Role` headers, remove `Authorization` header, call `chain.filter()`
    - On missing/malformed/expired token for a protected route: return HTTP 401 with `{"error":"Unauthorized"}`
    - _Requirements: 1.5, 1.6, 1.7_

  - [x] 2.5 Implement `RoleAuthFilter` (reactive `GatewayFilter`)
    - Accept a required role string at construction time
    - Read `X-User-Role` header; if role is insufficient return HTTP 403 with `{"error":"Forbidden"}`
    - _Requirements: 13.1, 13.2, 13.3, 13.4_

  - [x] 2.6 Implement `GatewayConfig` — define all routes via `RouteLocator`
    - Public routes (no auth): `POST /api/auth/login`, `POST /api/auth/register` → `http://auth-service:8081`
    - Auth routes (USER): `/api/auth/**` → `http://auth-service:8081`
    - Product read routes (USER): `GET /api/products/**` → `http://product-service:8082`
    - Product write routes (ADMIN): `POST /api/products`, `PUT /api/products/**`, `PATCH /api/products/**/toggle-active` → `http://product-service:8082`
    - Inventory routes (ADMIN): `POST /api/inventory/purchase`, `GET /api/inventory/purchases` → `http://inventory-service:8083`
    - Order USER routes: `POST /api/orders`, `GET /api/orders/my-orders` → `http://order-service:8084`
    - Order ADMIN/owner routes: `GET /api/orders`, `GET /api/orders/{id}` → `http://order-service:8084`
    - Apply `JwtAuthFilter` then `RoleAuthFilter` in the correct order per route
    - _Requirements: 1.1, 1.2, 1.3, 1.4, 1.8, 13.1, 13.2, 13.3_

  - [x] 2.7 Implement `CorsConfig`
    - Allow origin `http://localhost:4200`, all standard HTTP methods, all headers, `Authorization` exposed
    - _Requirements: 1.9, 12.3_

  - [x] 2.8 Write unit tests for `JwtUtil` and `JwtAuthFilter`
    - Test valid token → correct headers populated
    - Test expired token → 401 returned
    - Test missing header on protected route → 401 returned
    - Test valid token with wrong role → 403 returned
    - _Requirements: 1.5, 1.6, 1.7, 13.4_

  - [x] 2.9 Checkpoint — gateway compiles and unit tests pass
    - Run `mvn clean test -pl api-gateway`; ensure all tests pass, ask the user if questions arise.


- [x] 3. Implement `auth-service`
  - [x] 3.1 Create `microservices/auth-service/pom.xml`
    - Parent = microservices parent; dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`, `h2`, `jjwt-api`, `jjwt-impl`, `jjwt-jackson`, `lombok`, `jqwik` (test)
    - _Requirements: 2.7_

  - [x] 3.2 Create `AuthServiceApplication.java` and `application.yml`
    - Main class in `com.example.auth`; `@SpringBootApplication`
    - `application.yml`: `server.port=8081`, H2 file datasource at `/app/data/authdb`, `spring.jpa.hibernate.ddl-auto=update`, `jwt.secret` (from env), `jwt.expiration=86400000`
    - Disable Spring Security's default form login (service is stateless REST)
    - _Requirements: 2.5, 2.6, 2.7, 10.1_

  - [x] 3.3 Implement `User` and `PasswordResetToken` JPA entities
    - `User`: `id` (UUID), `username` (unique), `email` (unique), `passwordHash`, `role` (enum `USER`/`ADMIN`), `createdAt` (Instant)
    - `PasswordResetToken`: `id` (UUID), `token` (unique), `user` (ManyToOne), `expiresAt` (Instant), `used` (boolean)
    - _Requirements: 2.7, 2.8, 3.3, 10.1_

  - [x] 3.4 Implement `UserRepository` and `PasswordResetTokenRepository`
    - `UserRepository`: `findByUsername(String)`, `findByEmail(String)`, `existsByUsername(String)`, `existsByEmail(String)`
    - `PasswordResetTokenRepository`: `findByToken(String)`
    - _Requirements: 2.2, 2.4, 3.4_

  - [x] 3.5 Implement `JwtUtil`
    - `generateToken(userId, role)` → signed JWT (HMAC-SHA256, configurable secret, configurable expiry)
    - `extractUserId(token)`, `extractRole(token)`, `isTokenExpired(token)`
    - _Requirements: 2.1, 2.3, 2.5, 2.6_

  - [x] 3.6 Implement `AuthService`
    - `register(RegisterRequest)`: validate uniqueness, bcrypt-hash password, persist `User` with role USER, return JWT + username + role; throw `DuplicateResourceException` on conflict
    - `login(LoginRequest)`: load user by username, verify bcrypt hash, return JWT + username + role; throw `InvalidCredentialsException` on failure
    - `changePassword(userId, ChangePasswordRequest)`: verify current password, update hash; throw `InvalidCredentialsException` if current password wrong
    - `forgotPassword(email)`: generate UUID reset token, persist `PasswordResetToken` with 1-hour expiry, return token; throw `ResourceNotFoundException` if email unknown
    - `resetPassword(ResetPasswordRequest)`: load token, validate not expired and not used, update password hash, mark token used; throw `TokenExpiredException` if invalid
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.4, 3.5, 3.6_

  - [x] 3.7 Implement `AuthController`
    - `POST /api/auth/register` → `AuthService.register`; return 201 with `AuthResponse`
    - `POST /api/auth/login` → `AuthService.login`; return 200 with `AuthResponse`
    - `POST /api/auth/change-password` → read `X-User-Id` header, call `AuthService.changePassword`; return 200
    - `POST /api/auth/forgot-password` → `AuthService.forgotPassword`; return 200 with token
    - `POST /api/auth/reset-password` → `AuthService.resetPassword`; return 200
    - Implement `GlobalExceptionHandler` mapping `DuplicateResourceException`→409, `InvalidCredentialsException`→401, `ResourceNotFoundException`→404, `TokenExpiredException`→400, `MethodArgumentNotValidException`→400
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.4, 3.5, 3.6_

  - [ ]* 3.8 Write property test for JWT round-trip — claims preservation (Property 2)
    - File: `auth-service/src/test/java/com/example/auth/JwtRoundTripPropertyTest.java`
    - Generator: arbitrary UUID strings for `userId`, arbitrary role from `{USER, ADMIN}`
    - Generate JWT via `JwtUtil.generateToken`, parse back, assert `extractUserId` and `extractRole` match originals
    - Comment: `// Feature: microservices-kafka-migration, Property 2: JWT round-trip — claims preservation`
    - **Property 2: JWT round-trip — claims preservation**
    - **Validates: Requirements 1.5, 1.6, 2.1, 2.3, 2.5**

  - [ ]* 3.9 Write unit tests for `AuthService`
    - Test successful registration returns JWT with correct role
    - Test duplicate username → 409
    - Test duplicate email → 409
    - Test login with wrong password → 401
    - Test change-password with wrong current password → 401
    - Test forgot-password with unknown email → 404
    - Test reset-password with expired token → 400
    - Test reset-password with already-used token → 400
    - _Requirements: 2.1–2.8, 3.1–3.6_

  - [x] 3.10 Checkpoint — auth-service compiles and all tests pass
    - Run `mvn clean test -pl auth-service`; ensure all tests pass, ask the user if questions arise.


- [x] 4. Implement `product-service`
  - [x] 4.1 Create `microservices/product-service/pom.xml`
    - Parent = microservices parent; dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events` (local), `jqwik` (test), `spring-kafka-test` (test)
    - _Requirements: 4.1, 5.1_

  - [x] 4.2 Create `ProductServiceApplication.java` and `application.yml`
    - Main class in `com.example.product`; `@SpringBootApplication`, `@EnableScheduling`
    - `application.yml`: `server.port=8082`, H2 file datasource at `/app/data/productdb`, `spring.jpa.hibernate.ddl-auto=update`
    - Kafka: `bootstrap-servers=kafka:9092`, producer `key-serializer=StringSerializer`, `value-serializer=JsonSerializer`; consumer `group-id=product-service`, `key-deserializer=StringDeserializer`, `value-deserializer=JsonDeserializer`, `trusted-packages=com.example.events`
    - _Requirements: 4.1, 10.2_

  - [x] 4.3 Implement `Product` and `ProcessedOrderId` JPA entities
    - `Product`: `id` (UUID), `sku` (unique), `name`, `unitPrice` (BigDecimal), `stockQuantity` (int), `minStockLevel` (int, default 0), `active` (boolean, default true), `version` (Long, `@Version`)
    - `ProcessedOrderId`: `orderId` (UUID, `@Id`) — idempotency table
    - _Requirements: 4.1, 4.8, 5.5, 10.2_

  - [x] 4.4 Implement `ProductRepository` and `ProcessedOrderIdRepository`
    - `ProductRepository`: `findBySkuIgnoreCase(String)`, `findAllByOrderByNameAsc()`
    - `ProcessedOrderIdRepository`: extends `JpaRepository<ProcessedOrderId, UUID>`
    - _Requirements: 4.2, 4.6_

  - [x] 4.5 Implement `StockEventProducer`
    - Inject `KafkaTemplate<String, KafkaEvent<?>>`
    - `publishStockReserved(StockReservedPayload)` → topic `stock.reserved`
    - `publishStockReservationFailed(StockReservationFailedPayload)` → topic `stock.reservation.failed`
    - `publishStockLow(StockLowPayload)` → topic `stock.low`
    - Use `orderId` / `productId` as Kafka message key
    - _Requirements: 5.2, 5.3, 5.4, 9.1_

  - [x] 4.6 Implement `ProductService`
    - `createProduct(CreateProductRequest)`: validate unique SKU, persist, call internal sync endpoint on inventory-service (`POST /api/inventory/products/sync`) via `RestTemplate`; return 201
    - `updateProduct(id, UpdateProductRequest)`: load, update fields, save; throw `OptimisticLockingException` on `ObjectOptimisticLockingFailureException`
    - `toggleActive(id)`: flip `active` flag, save
    - `getAll()`: `findAllByOrderByNameAsc()`
    - `getById(id)`: find or throw `ResourceNotFoundException`
    - `reserveStock(OrderCreatedPayload)`: wrapped in `@Transactional`; check `ProcessedOrderId` for idempotency; for each line item validate active + sufficient stock; on all-pass deduct quantities, insert `ProcessedOrderId`, call `StockEventProducer.publishStockReserved`; for each product where new stock < minStockLevel call `publishStockLow`; on any failure call `publishStockReservationFailed` (no stock changes committed)
    - _Requirements: 4.1–4.9, 5.1–5.5_

  - [x] 4.7 Implement `ProductController`
    - `POST /api/products` (ADMIN via gateway header check) → `createProduct`; 201
    - `GET /api/products` → `getAll`; 200
    - `GET /api/products/{id}` → `getById`; 200
    - `PUT /api/products/{id}` → `updateProduct`; 200
    - `PATCH /api/products/{id}/toggle-active` → `toggleActive`; 200
    - Read `X-User-Role` header for any service-level role guard needed
    - Implement `GlobalExceptionHandler` for this service
    - _Requirements: 4.1–4.9_

  - [x] 4.8 Implement `OrderCreatedConsumer`
    - `@KafkaListener(topics = "order.created", groupId = "product-service")`
    - Deserialise to `KafkaEvent<OrderCreatedPayload>`, call `ProductService.reserveStock`
    - Wrap in try/catch; log ERROR with raw payload on exception; do not rethrow
    - _Requirements: 5.1, 5.2, 5.3, 5.5_

  - [ ]* 4.9 Write property test for stock reservation idempotency (Property 3)
    - File: `product-service/src/test/java/com/example/product/StockReservationIdempotencyPropertyTest.java`
    - Generator: arbitrary active `Product` with `stockQuantity >= 1`, arbitrary `OrderCreatedPayload` requesting ≤ available stock
    - Process the same event N times (N drawn from 2–5); assert final `stockQuantity` equals initial minus requested (deducted exactly once)
    - Comment: `// Feature: microservices-kafka-migration, Property 3: Stock reservation idempotency`
    - **Property 3: Stock reservation idempotency**
    - **Validates: Requirements 5.5**

  - [ ]* 4.10 Write property test for stock reservation correctness (Property 5)
    - File: `product-service/src/test/java/com/example/product/StockReservationCorrectnessPropertyTest.java`
    - Generator: arbitrary list of active products each with sufficient stock, matching order line items
    - Assert: after processing, each product's `stockQuantity` reduced by exactly the requested quantity and `stock.reserved` event published
    - Comment: `// Feature: microservices-kafka-migration, Property 5: Stock reservation correctness`
    - **Property 5: Stock reservation correctness**
    - **Validates: Requirements 5.1, 5.2**

  - [ ]* 4.11 Write property test for stock reservation failure correctness (Property 6)
    - File: `product-service/src/test/java/com/example/product/StockReservationFailurePropertyTest.java`
    - Generator: arbitrary order where at least one item has insufficient stock or inactive product
    - Assert: no stock quantities change and `stock.reservation.failed` event published
    - Comment: `// Feature: microservices-kafka-migration, Property 6: Stock reservation failure correctness`
    - **Property 6: Stock reservation failure correctness**
    - **Validates: Requirements 5.3**

  - [ ]* 4.12 Write property test for low-stock alert threshold (Property 7)
    - File: `product-service/src/test/java/com/example/product/LowStockAlertPropertyTest.java`
    - Generator: arbitrary product with `minStockLevel > 0`, reservation quantity that brings `stockQuantity` strictly below `minStockLevel`
    - Assert: `stock.low` event published for that product after reservation
    - Comment: `// Feature: microservices-kafka-migration, Property 7: Low-stock alert threshold`
    - **Property 7: Low-stock alert threshold**
    - **Validates: Requirements 5.4**

  - [ ]* 4.13 Write unit tests for `ProductService`
    - Test create product with duplicate SKU → 409
    - Test update product with stale version → 409
    - Test toggle-active flips flag correctly
    - Test `getById` with unknown id → 404
    - Test `reserveStock` with all sufficient stock → stock deducted, `stock.reserved` published
    - Test `reserveStock` with one insufficient item → no stock changed, `stock.reservation.failed` published
    - Test `reserveStock` with inactive product → `stock.reservation.failed` published
    - _Requirements: 4.1–4.9, 5.1–5.5_

  - [x] 4.14 Checkpoint — product-service compiles and all tests pass
    - Run `mvn clean test -pl product-service`; ensure all tests pass, ask the user if questions arise.


- [x] 5. Implement `inventory-service`
  - [x] 5.1 Create `microservices/inventory-service/pom.xml`
    - Parent = microservices parent; dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events` (local), `jqwik` (test), `spring-kafka-test` (test)
    - _Requirements: 6.1_

  - [x] 5.2 Create `InventoryServiceApplication.java` and `application.yml`
    - Main class in `com.example.inventory`; `@SpringBootApplication`
    - `application.yml`: `server.port=8083`, H2 file datasource at `/app/data/inventorydb`, `spring.jpa.hibernate.ddl-auto=update`
    - Kafka: `bootstrap-servers=kafka:9092`, producer JSON serialiser; consumer `group-id=inventory-service`, trusted packages
    - _Requirements: 6.1, 10.3_

  - [x] 5.3 Implement `LocalProduct` and `Purchase` JPA entities
    - `LocalProduct`: `productId` (UUID, `@Id`), `sku`, `name`, `stockQuantity` (int)
    - `Purchase`: `id` (UUID), `productId` (UUID), `sku`, `quantityAdded` (int), `unitCost` (BigDecimal), `purchasedAt` (Instant)
    - _Requirements: 6.1, 6.5, 6.6, 10.3_

  - [x] 5.4 Implement `LocalProductRepository` and `PurchaseRepository`
    - `LocalProductRepository`: extends `JpaRepository<LocalProduct, UUID>`
    - `PurchaseRepository`: `findAllByOrderByPurchasedAtDesc()`
    - _Requirements: 6.2, 6.5_

  - [x] 5.5 Implement `StockPurchasedProducer`
    - `publishStockPurchased(StockPurchasedPayload)` → topic `stock.purchased`
    - Use `productId` as Kafka message key
    - _Requirements: 6.4, 9.1_

  - [x] 5.6 Implement `InventoryService`
    - `purchase(PurchaseRequest)`: load `LocalProduct` by `productId` (throw 404 if absent); validate `quantity > 0` (throw 400 if not); increment `stockQuantity`; persist `Purchase`; call `StockPurchasedProducer.publishStockPurchased`; return updated product DTO
    - `getPurchases()`: `findAllByOrderByPurchasedAtDesc()`
    - `syncProduct(LocalProduct)`: upsert `LocalProduct` — called by the internal sync endpoint
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6_

  - [x] 5.7 Implement `InventoryController`
    - `POST /api/inventory/purchase` → `InventoryService.purchase`; 200 with updated product
    - `GET /api/inventory/purchases` → `InventoryService.getPurchases`; 200
    - `POST /api/inventory/products/sync` (internal, not exposed through gateway) → `InventoryService.syncProduct`; 200
    - Implement `GlobalExceptionHandler` for this service
    - _Requirements: 6.1–6.6_

  - [ ]* 5.8 Write unit tests for `InventoryService`
    - Test purchase with unknown productId → 404
    - Test purchase with quantity ≤ 0 → 400
    - Test successful purchase → `stockQuantity` incremented, `stock.purchased` event published
    - Test `getPurchases` returns records ordered by `purchasedAt` descending
    - _Requirements: 6.1–6.6_

  - [x] 5.9 Checkpoint — inventory-service compiles and all tests pass
    - Run `mvn clean test -pl inventory-service`; ensure all tests pass, ask the user if questions arise.


- [x] 6. Implement `order-service`
  - [x] 6.1 Create `microservices/order-service/pom.xml`
    - Parent = microservices parent; dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events` (local), `jqwik` (test), `spring-kafka-test` (test)
    - _Requirements: 7.1_

  - [x] 6.2 Create `OrderServiceApplication.java` and `application.yml`
    - Main class in `com.example.order`; `@SpringBootApplication`, `@EnableScheduling`
    - `application.yml`: `server.port=8084`, H2 file datasource at `/app/data/orderdb`, `spring.jpa.hibernate.ddl-auto=update`
    - Kafka: `bootstrap-servers=kafka:9092`, producer JSON serialiser; consumer `group-id=order-service`, trusted packages
    - `saga.timeout-seconds=30`
    - _Requirements: 7.1, 7.9, 10.4_

  - [x] 6.3 Implement `Order` and `OrderLineItem` JPA entities
    - `Order`: `id` (UUID), `userId` (UUID), `status` (enum `PENDING`/`CONFIRMED`/`FAILED`), `failureReason` (String, nullable), `createdAt` (Instant), `updatedAt` (Instant)
    - `OrderLineItem`: `id` (UUID), `order` (ManyToOne), `productId` (UUID), `quantity` (int)
    - _Requirements: 7.1, 7.4, 10.4_

  - [x] 6.4 Implement `OrderRepository` and `OrderLineItemRepository`
    - `OrderRepository`: `findByUserIdOrderByCreatedAtDesc(UUID)`, `findAllByOrderByCreatedAtDesc()`, `findByStatusAndCreatedAtBefore(OrderStatus, Instant)` (for saga timeout)
    - _Requirements: 7.4, 7.5, 7.9_

  - [x] 6.5 Implement `OrderCreatedProducer`
    - `publishOrderCreated(OrderCreatedPayload)` → topic `order.created`
    - Use `orderId` as Kafka message key
    - _Requirements: 7.1, 9.1_

  - [x] 6.6 Implement `OrderService`
    - `createOrder(CreateOrderRequest, userId)`: validate each line item `quantity > 0`; persist `Order` (PENDING) with `OrderLineItem`s; call `OrderCreatedProducer.publishOrderCreated`; return order DTO
    - `confirmOrder(orderId)`: `@Transactional`; load order; if already non-PENDING skip (idempotency); set status CONFIRMED, `updatedAt=now()`; publish `order.confirmed`
    - `failOrder(orderId, reason)`: `@Transactional`; load order; if already non-PENDING skip (idempotency); set status FAILED, `failureReason`, `updatedAt=now()`; publish `order.failed`
    - `getMyOrders(userId)`: `findByUserIdOrderByCreatedAtDesc`
    - `getAllOrders()`: `findAllByOrderByCreatedAtDesc`
    - `getOrderById(id, requestingUserId, requestingRole)`: load order; if role != ADMIN and userId != order.userId throw `ForbiddenException` (→ 403)
    - `timeoutPendingOrders()`: `@Scheduled(fixedDelay = 10000)`; find PENDING orders older than `saga.timeout-seconds`; call `failOrder` for each with reason "Saga timeout"
    - _Requirements: 7.1–7.9_

  - [x] 6.7 Implement `OrderController`
    - `POST /api/orders` → read `X-User-Id`, call `OrderService.createOrder`; 201
    - `GET /api/orders/my-orders` → read `X-User-Id`, call `getMyOrders`; 200
    - `GET /api/orders` → `getAllOrders`; 200
    - `GET /api/orders/{id}` → read `X-User-Id` and `X-User-Role`, call `getOrderById`; 200
    - Implement `GlobalExceptionHandler` for this service (including `ForbiddenException`→403)
    - _Requirements: 7.1, 7.4, 7.5, 7.6, 7.7_

  - [x] 6.8 Implement `StockReservedConsumer`
    - `@KafkaListener(topics = "stock.reserved", groupId = "order-service")`
    - Deserialise to `KafkaEvent<StockReservedPayload>`, call `OrderService.confirmOrder(orderId)`
    - Wrap in try/catch; log ERROR on exception; do not rethrow
    - _Requirements: 7.2, 7.8_

  - [x] 6.9 Implement `StockReservationFailedConsumer`
    - `@KafkaListener(topics = "stock.reservation.failed", groupId = "order-service")`
    - Deserialise to `KafkaEvent<StockReservationFailedPayload>`, call `OrderService.failOrder(orderId, reason)`
    - Wrap in try/catch; log ERROR on exception; do not rethrow
    - _Requirements: 7.3, 7.8_

  - [ ]* 6.10 Write property test for order saga status idempotency (Property 4)
    - File: `order-service/src/test/java/com/example/order/OrderSagaIdempotencyPropertyTest.java`
    - Generator: arbitrary PENDING `Order`, arbitrary `stock.reserved` or `stock.reservation.failed` event matching that order
    - Process the same event N times (N drawn from 2–5); assert order ends in the same terminal status (CONFIRMED or FAILED) as processing it once
    - Comment: `// Feature: microservices-kafka-migration, Property 4: Order saga status idempotency`
    - **Property 4: Order saga status idempotency**
    - **Validates: Requirements 7.8**

  - [ ]* 6.11 Write property test for order ownership enforcement (Property 8)
    - File: `order-service/src/test/java/com/example/order/OrderOwnershipPropertyTest.java`
    - Generator: arbitrary `Order` with a given `userId`, arbitrary different `userId` without ADMIN role
    - Assert: `OrderService.getOrderById` throws `ForbiddenException` (→ HTTP 403) for non-owner non-admin
    - Comment: `// Feature: microservices-kafka-migration, Property 8: Order ownership enforcement`
    - **Property 8: Order ownership enforcement**
    - **Validates: Requirements 7.7**

  - [ ]* 6.12 Write unit tests for `OrderService`
    - Test `createOrder` persists PENDING order and publishes `order.created`
    - Test `confirmOrder` transitions PENDING → CONFIRMED and publishes `order.confirmed`
    - Test `failOrder` transitions PENDING → FAILED and publishes `order.failed`
    - Test `confirmOrder` called twice on same order → status remains CONFIRMED (idempotency)
    - Test `failOrder` called twice on same order → status remains FAILED (idempotency)
    - Test `getOrderById` by non-owner non-admin → 403
    - Test `getOrderById` by owner → 200
    - Test `getOrderById` by ADMIN → 200
    - Test `timeoutPendingOrders` marks old PENDING orders as FAILED with "Saga timeout"
    - _Requirements: 7.1–7.9_

  - [x] 6.13 Checkpoint — order-service compiles and all tests pass
    - Run `mvn clean test -pl order-service`; ensure all tests pass, ask the user if questions arise.


- [x] 7. Implement `notification-service`
  - [x] 7.1 Create `microservices/notification-service/pom.xml`
    - Parent = microservices parent; dependencies: `spring-boot-starter` (no web), `spring-kafka`, `lombok`, `shared-events` (local), `spring-kafka-test` (test)
    - No JPA, no H2 — stateless service
    - _Requirements: 8.5, 10.5_

  - [x] 7.2 Create `NotificationServiceApplication.java` and `application.yml`
    - Main class in `com.example.notification`; `@SpringBootApplication`
    - `application.yml`: `server.port=8085` (management only), Kafka `bootstrap-servers=kafka:9092`, consumer trusted packages
    - _Requirements: 8.5, 10.5_

  - [x] 7.3 Implement `OrderConfirmedConsumer`
    - `@KafkaListener(topics = "order.confirmed", groupId = "notification-order-confirmed")`
    - Deserialise to `KafkaEvent<OrderConfirmedPayload>`; log INFO: `"Order confirmed: orderId={}, userId={}"`
    - Wrap in try/catch; log ERROR with raw payload on exception; do not rethrow
    - _Requirements: 8.1, 8.5, 8.6_

  - [x] 7.4 Implement `OrderFailedConsumer`
    - `@KafkaListener(topics = "order.failed", groupId = "notification-order-failed")`
    - Deserialise to `KafkaEvent<OrderFailedPayload>`; log WARN: `"Order failed: orderId={}, userId={}, reason={}"`
    - Wrap in try/catch; log ERROR with raw payload on exception; do not rethrow
    - _Requirements: 8.2, 8.5, 8.6_

  - [x] 7.5 Implement `StockPurchasedConsumer`
    - `@KafkaListener(topics = "stock.purchased", groupId = "notification-stock-purchased")`
    - Deserialise to `KafkaEvent<StockPurchasedPayload>`; log INFO: `"Stock purchased: productId={}, sku={}, quantityAdded={}, newStockQuantity={}"`
    - Wrap in try/catch; log ERROR with raw payload on exception; do not rethrow
    - _Requirements: 8.3, 8.5, 8.6_

  - [x] 7.6 Implement `StockLowConsumer`
    - `@KafkaListener(topics = "stock.low", groupId = "notification-stock-low")`
    - Deserialise to `KafkaEvent<StockLowPayload>`; log WARN: `"Low stock alert: productId={}, sku={}, currentStockQuantity={}"`
    - Wrap in try/catch; log ERROR with raw payload on exception; do not rethrow
    - _Requirements: 8.4, 8.5, 8.6_

  - [ ]* 7.7 Write unit tests for all four consumers
    - Test each consumer logs at the correct level (INFO or WARN) with the correct fields
    - Test that an exception during processing is caught, logged at ERROR, and does not propagate
    - Use `@EmbeddedKafka` or mock the `KafkaListenerContainerFactory` for wiring tests
    - _Requirements: 8.1–8.6_

  - [x] 7.8 Checkpoint — notification-service compiles and all tests pass
    - Run `mvn clean test -pl notification-service`; ensure all tests pass, ask the user if questions arise.


- [x] 8. Create `microservices/docker-compose.yml`
  - [x] 8.1 Define Kafka (KRaft mode) service
    - Image: `bitnami/kafka:3.7`
    - Environment: `KAFKA_CFG_NODE_ID=1`, `KAFKA_CFG_PROCESS_ROLES=broker,controller`, `KAFKA_CFG_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093`, `KAFKA_CFG_ADVERTISED_LISTENERS=PLAINTEXT://kafka:9092`, `KAFKA_CFG_CONTROLLER_QUORUM_VOTERS=1@kafka:9093`, `KAFKA_CFG_CONTROLLER_LISTENER_NAMES=CONTROLLER`
    - Health check: `kafka-topics.sh --bootstrap-server localhost:9092 --list`; interval 10s, timeout 5s, retries 10
    - _Requirements: 11.1, 11.2, 11.4, 11.6_

  - [x] 8.2 Define `api-gateway` service
    - `build: ./api-gateway`; `ports: ["8080:8080"]`; `environment: JWT_SECRET=${JWT_SECRET}`; `depends_on: kafka: {condition: service_healthy}`
    - _Requirements: 11.1, 11.2, 11.3_

  - [x] 8.3 Define `auth-service` service
    - `build: ./auth-service`; `ports: ["8081:8081"]`; `environment: JWT_SECRET=${JWT_SECRET}`; `volumes: auth-data:/app/data`
    - No Kafka dependency (auth-service is synchronous only)
    - _Requirements: 11.1, 11.3, 11.5_

  - [x] 8.4 Define `product-service` service
    - `build: ./product-service`; `ports: ["8082:8082"]`; `depends_on: kafka: {condition: service_healthy}`; `volumes: product-data:/app/data`
    - _Requirements: 11.1, 11.2, 11.3, 11.5_

  - [x] 8.5 Define `inventory-service` service
    - `build: ./inventory-service`; `ports: ["8083:8083"]`; `depends_on: kafka: {condition: service_healthy}`; `volumes: inventory-data:/app/data`
    - _Requirements: 11.1, 11.2, 11.3, 11.5_

  - [x] 8.6 Define `order-service` service
    - `build: ./order-service`; `ports: ["8084:8084"]`; `depends_on: kafka: {condition: service_healthy}`; `volumes: order-data:/app/data`
    - _Requirements: 11.1, 11.2, 11.3, 11.5_

  - [x] 8.7 Define `notification-service` service
    - `build: ./notification-service`; `ports: ["8085:8085"]`; `depends_on: kafka: {condition: service_healthy}`
    - No volume (stateless)
    - _Requirements: 11.1, 11.2, 11.3_

  - [x] 8.8 Declare named volumes and create `.env.example`
    - Declare volumes: `auth-data`, `product-data`, `inventory-data`, `order-data`
    - Create `microservices/.env.example` with `JWT_SECRET=change-me-in-production`
    - Add `microservices/.env` to `.gitignore`
    - _Requirements: 11.5_

  - [x] 8.9 Add `Dockerfile` to each service module
    - Multi-stage Dockerfile: stage 1 `maven:3.9-eclipse-temurin-17` builds the JAR; stage 2 `eclipse-temurin:17-jre` runs it
    - `ENTRYPOINT ["java", "-jar", "app.jar"]`; expose the service's port
    - _Requirements: 11.1_

  - [x] 8.10 Checkpoint — Docker Compose configuration is complete
    - Verify `docker compose config` parses without errors; ensure all service names, ports, and volume mounts match the design, ask the user if questions arise.


- [x] 9. Update Angular frontend to point at the API Gateway
  - [x] 9.1 Update `frontend/src/environments/environment.ts` and `environment.development.ts`
    - Change `apiUrl` (or equivalent base URL constant) from `http://localhost:8080/api` to `http://localhost:8080/api` (no change needed if already correct; verify the value matches the gateway port)
    - If the monolith ran on a different port, update both environment files
    - _Requirements: 12.1, 12.2_

  - [x] 9.2 Verify `HttpInterceptor` sends `Authorization: Bearer <token>` header
    - Open `frontend/src/app/core/interceptors/` and confirm the existing interceptor attaches the JWT from storage to every outgoing request
    - If the interceptor reads from a different storage key than the new auth-service response uses, align the key names
    - _Requirements: 12.4_

  - [x] 9.3 Verify API response shapes match between monolith and microservices
    - Compare `AuthResponse`, `ProductDTO`, `PurchaseResponse`, and order response DTOs in the new services against the Angular service models in `frontend/src/app/core/services/`
    - Fix any field name mismatches so the Angular app requires no template changes
    - _Requirements: 12.2_

  - [ ]* 9.4 Write a smoke-test checklist (manual verification steps)
    - Document the sequence: register → login → create product → purchase stock → place order → verify order confirmed
    - This is a reference for manual testing only; no automated test code is produced here
    - _Requirements: 12.1, 12.2, 12.3, 12.4_

  - [x] 9.5 Final checkpoint — full build passes
    - Run `mvn clean install` from `microservices/` to build all modules and run all tests
    - Confirm zero compilation errors and zero test failures across all modules
    - Ensure all tests pass, ask the user if questions arise.

---

## Notes

- Tasks marked with `*` are optional and can be skipped for a faster MVP build.
- Each task references specific requirements for traceability.
- Checkpoints ensure incremental validation after each service is complete.
- Property tests validate universal correctness properties using jqwik 1.8.4 (already in the monolith's pom.xml).
- Unit tests validate specific examples and edge cases.
- The `shared/events` library must be installed locally (`mvn install`) before any service that depends on it can compile.
- All services trust `X-User-Id` and `X-User-Role` headers forwarded by the gateway; they do **not** perform independent JWT validation.
- The internal `POST /api/inventory/products/sync` endpoint is called by `product-service` after creating a product and is **not** exposed through the gateway.
- Docker Compose uses Bitnami Kafka in KRaft mode (no Zookeeper required).
