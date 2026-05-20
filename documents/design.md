# Design Document: Microservices Kafka Migration

## Overview

This document describes the technical design for migrating the Shop Inventory Management monolith (`backend/`) to a choreography-based microservices architecture. The monolith is a single Spring Boot 3.2 / Java 17 application; the target is six independent services plus an API Gateway, all communicating asynchronously through Apache Kafka, orchestrated via Docker Compose.

The Angular 17 frontend continues to talk to a single entry point at `http://localhost:8080` (the API Gateway). No frontend code changes are required beyond the API base URL.

### Key Design Decisions

| Decision | Choice | Rationale |
|---|---|---|
| Service framework | Spring Boot 3.2, Java 17, Maven | Matches existing monolith stack |
| Gateway | Spring Cloud Gateway | Native reactive routing, JWT filter support |
| Messaging | Spring Kafka (Bitnami Kafka KRaft) | No Zookeeper needed, simpler Docker Compose |
| Database per service | H2 file-based | Zero-dependency local dev, data isolation |
| Shared events | Maven module `shared/events` | Single source of truth for event schemas |
| JWT propagation | Gateway validates; downstream trusts headers | Avoids duplicating JWT logic in every service |
| Saga pattern | Choreography (no orchestrator) | Loose coupling; each service reacts to events |

---

## Architecture

### System Context

```mermaid
graph TD
    FE["Angular 17\nfrontend :4200"]
    GW["API Gateway\n:8080"]
    AS["Auth Service\n:8081"]
    PS["Product Service\n:8082"]
    IS["Inventory Service\n:8083"]
    OS["Order Service\n:8084"]
    NS["Notification Service\n:8085"]
    KF["Kafka (KRaft)\n:9092"]

    FE -->|HTTP| GW
    GW -->|HTTP| AS
    GW -->|HTTP| PS
    GW -->|HTTP| IS
    GW -->|HTTP| OS
    OS -->|order.created| KF
    PS -->|stock.reserved\nstock.reservation.failed\nstock.low| KF
    IS -->|stock.purchased| KF
    OS -->|order.confirmed\norder.failed| KF
    NS -->|consumes all events| KF
    KF -->|order.created| PS
    KF -->|stock.reserved\nstock.reservation.failed| OS
```

### Request Flow — Synchronous (HTTP)

1. Angular sends `Authorization: Bearer <token>` to Gateway on port 8080.
2. Gateway's `JwtAuthFilter` validates the JWT (signature + expiry) using the shared secret.
3. On success, Gateway strips the `Authorization` header and adds `X-User-Id` and `X-User-Role` headers, then proxies to the downstream service.
4. Downstream services read identity from those headers; they do **not** validate JWTs independently.

### Request Flow — Asynchronous (Order Saga)

```mermaid
sequenceDiagram
    participant U as User
    participant GW as API Gateway
    participant OS as Order Service
    participant K as Kafka
    participant PS as Product Service
    participant NS as Notification Service

    U->>GW: POST /api/orders
    GW->>OS: POST /api/orders (X-User-Id, X-User-Role)
    OS->>OS: Persist order (PENDING)
    OS->>K: order.created
    K->>PS: order.created
    alt Stock available
        PS->>PS: Deduct stock
        PS->>K: stock.reserved
        K->>OS: stock.reserved
        OS->>OS: Update order → CONFIRMED
        OS->>K: order.confirmed
        K->>NS: order.confirmed (log INFO)
    else Insufficient stock
        PS->>K: stock.reservation.failed
        K->>OS: stock.reservation.failed
        OS->>OS: Update order → FAILED
        OS->>K: order.failed
        K->>NS: order.failed (log WARN)
    end
```

### Saga Timeout

Order Service schedules a `@Scheduled` task that runs every 10 seconds and marks any PENDING order older than the configured timeout (default 30 s) as FAILED with reason "Saga timeout".

---

## Components and Interfaces

### 1. `shared/events` — Maven Module

A plain Java library (no Spring Boot, no `main` class). Contains only event POJOs and is imported by all producer/consumer services.

**Package:** `com.example.events`

| Class | Fields |
|---|---|
| `KafkaEvent<T>` | `eventId` (UUID), `eventType` (String), `occurredAt` (Instant), `payload` (T) |
| `OrderCreatedPayload` | `orderId`, `userId`, `items` (List\<OrderItem\>) |
| `OrderItem` | `productId`, `quantity` |
| `StockReservedPayload` | `orderId`, `items` (List\<ReservedItem\>) |
| `ReservedItem` | `productId`, `reservedQuantity` |
| `StockReservationFailedPayload` | `orderId`, `reason` |
| `OrderConfirmedPayload` | `orderId`, `userId` |
| `OrderFailedPayload` | `orderId`, `userId`, `reason` |
| `StockPurchasedPayload` | `productId`, `sku`, `quantityAdded`, `newStockQuantity` |
| `StockLowPayload` | `productId`, `sku`, `currentStockQuantity` |

All classes use Lombok `@Data @NoArgsConstructor @AllArgsConstructor`. Jackson serialises them to/from JSON.

### 2. `api-gateway`

**Dependencies:** `spring-cloud-starter-gateway`, `spring-boot-starter-security`, `jjwt-api/impl/jackson`

**Key components:**

| Class | Responsibility |
|---|---|
| `JwtAuthFilter` (GatewayFilter) | Validates JWT; populates `X-User-Id`, `X-User-Role`; rejects with 401 on failure |
| `RoleAuthFilter` (GatewayFilter) | Checks `X-User-Role` against route-level role requirements; rejects with 403 |
| `GatewayConfig` | Defines `RouteLocator` bean with all route predicates and filter chains |
| `CorsConfig` | Configures CORS to allow `http://localhost:4200` |
| `JwtUtil` | Stateless JWT parsing (shared logic with auth-service via same secret) |

**Route table:**

| Predicate | Downstream | Auth required | Role required |
|---|---|---|---|
| `POST /api/auth/login`, `POST /api/auth/register` | auth-service:8081 | No | — |
| `/api/auth/**` | auth-service:8081 | Yes | USER |
| `GET /api/products/**` | product-service:8082 | Yes | USER |
| `POST /api/products`, `PUT /api/products/**`, `PATCH /api/products/**/toggle-active` | product-service:8082 | Yes | ADMIN |
| `POST /api/inventory/purchase`, `GET /api/inventory/purchases` | inventory-service:8083 | Yes | ADMIN |
| `POST /api/orders`, `GET /api/orders/my-orders` | order-service:8084 | Yes | USER |
| `GET /api/orders`, `GET /api/orders/{id}` | order-service:8084 | Yes | USER |

### 3. `auth-service`

**Dependencies:** `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`, `h2`, `jjwt`, `lombok`

**Key components:**

| Class | Responsibility |
|---|---|
| `AuthController` | `POST /api/auth/register`, `/login`, `/change-password`, `/forgot-password`, `/reset-password` |
| `AuthService` | Registration, login, password change/reset logic |
| `JwtUtil` | JWT generation and parsing (HMAC-SHA256) |
| `User` (entity) | `id`, `username`, `email`, `passwordHash`, `role`, `createdAt` |
| `PasswordResetToken` (entity) | `id`, `token`, `user`, `expiresAt`, `used` |
| `UserRepository` | `findByUsername`, `findByEmail` |
| `PasswordResetTokenRepository` | `findByToken` |

**No Kafka involvement.** Auth service is purely synchronous.

### 4. `product-service`

**Dependencies:** `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events`

**Key components:**

| Class | Responsibility |
|---|---|
| `ProductController` | CRUD endpoints; reads `X-User-Role` header for role checks |
| `ProductService` | Business logic; optimistic locking; stock deduction |
| `OrderCreatedConsumer` | Consumes `order.created`; drives stock reservation |
| `StockEventProducer` | Publishes `stock.reserved`, `stock.reservation.failed`, `stock.low` |
| `Product` (entity) | `id`, `sku`, `name`, `unitPrice`, `stockQuantity`, `minStockLevel`, `active`, `version` |
| `ProcessedOrderId` (entity) | `orderId` — idempotency table |

**Idempotency:** Before processing an `order.created` event, the consumer checks `ProcessedOrderId` table. If the `orderId` already exists, the event is skipped. On success, the `orderId` is inserted atomically within the same transaction as the stock deduction.

### 5. `inventory-service`

**Dependencies:** `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events`

**Key components:**

| Class | Responsibility |
|---|---|
| `InventoryController` | `POST /api/inventory/purchase`, `GET /api/inventory/purchases` |
| `InventoryService` | Validates purchase; updates local product stock; persists purchase record |
| `StockPurchasedProducer` | Publishes `stock.purchased` event |
| `Purchase` (entity) | `id`, `productId`, `sku`, `quantityAdded`, `unitCost`, `purchasedAt` |
| `LocalProduct` (entity) | `productId`, `sku`, `name`, `stockQuantity` — local read model |

**Local product data:** Inventory Service maintains a `LocalProduct` table seeded from Product Service via a `stock.purchased` event feedback loop and an initial data-sync endpoint (or pre-seeded via Docker Compose init). This avoids synchronous calls to Product Service.

> **Design decision:** For the initial implementation, Inventory Service exposes a `POST /api/inventory/products/sync` internal endpoint (not exposed through the gateway) that Product Service calls after creating a product. This is simpler than a full event-sourced read model for the MVP.

### 6. `order-service`

**Dependencies:** `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-kafka`, `h2`, `lombok`, `shared-events`

**Key components:**

| Class | Responsibility |
|---|---|
| `OrderController` | `POST /api/orders`, `GET /api/orders`, `GET /api/orders/my-orders`, `GET /api/orders/{id}` |
| `OrderService` | Creates orders; handles saga responses; enforces ownership |
| `OrderCreatedProducer` | Publishes `order.created` |
| `StockReservedConsumer` | Consumes `stock.reserved`; transitions order to CONFIRMED |
| `StockReservationFailedConsumer` | Consumes `stock.reservation.failed`; transitions order to FAILED |
| `SagaTimeoutScheduler` | `@Scheduled` task; marks timed-out PENDING orders as FAILED |
| `Order` (entity) | `id`, `userId`, `status`, `createdAt`, `updatedAt`, `failureReason` |
| `OrderLineItem` (entity) | `id`, `order`, `productId`, `quantity` |

**Order status state machine:**

```
PENDING → CONFIRMED  (on stock.reserved)
PENDING → FAILED     (on stock.reservation.failed OR saga timeout)
```

### 7. `notification-service`

**Dependencies:** `spring-boot-starter`, `spring-kafka`, `lombok`, `shared-events`

No web layer, no database. Pure Kafka consumer.

| Class | Responsibility |
|---|---|
| `OrderConfirmedConsumer` | Logs INFO on `order.confirmed` |
| `OrderFailedConsumer` | Logs WARN on `order.failed` |
| `StockPurchasedConsumer` | Logs INFO on `stock.purchased` |
| `StockLowConsumer` | Logs WARN on `stock.low` |

Each consumer uses a dedicated consumer group (`notification-order-confirmed`, etc.) and catches all exceptions to log ERROR and continue.

---

## Data Models

### Kafka Topics

| Topic | Producer | Consumers |
|---|---|---|
| `order.created` | Order Service | Product Service |
| `stock.reserved` | Product Service | Order Service |
| `stock.reservation.failed` | Product Service | Order Service |
| `order.confirmed` | Order Service | Notification Service |
| `order.failed` | Order Service | Notification Service |
| `stock.purchased` | Inventory Service | Notification Service |
| `stock.low` | Product Service | Notification Service |

All topics use 1 partition, replication factor 1 (single-broker local dev). Topics are auto-created by Spring Kafka on first publish.

### Event Schema (JSON)

Every Kafka message follows the envelope:

```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440000",
  "eventType": "order.created",
  "occurredAt": "2024-01-15T10:30:00Z",
  "payload": { ... }
}
```

#### `order.created` payload
```json
{
  "orderId": "uuid",
  "userId": "uuid",
  "items": [{ "productId": "uuid", "quantity": 2 }]
}
```

#### `stock.reserved` payload
```json
{
  "orderId": "uuid",
  "items": [{ "productId": "uuid", "reservedQuantity": 2 }]
}
```

#### `stock.reservation.failed` payload
```json
{ "orderId": "uuid", "reason": "Insufficient stock for product SKU-001" }
```

#### `order.confirmed` payload
```json
{ "orderId": "uuid", "userId": "uuid" }
```

#### `order.failed` payload
```json
{ "orderId": "uuid", "userId": "uuid", "reason": "Insufficient stock for product SKU-001" }
```

#### `stock.purchased` payload
```json
{ "productId": "uuid", "sku": "SKU-001", "quantityAdded": 50, "newStockQuantity": 150 }
```

#### `stock.low` payload
```json
{ "productId": "uuid", "sku": "SKU-001", "currentStockQuantity": 3 }
```

### Database Schemas

#### auth-service H2

```sql
CREATE TABLE users (
    id UUID PRIMARY KEY,
    username VARCHAR(50) UNIQUE NOT NULL,
    email VARCHAR(255) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(10) NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE password_reset_tokens (
    id UUID PRIMARY KEY,
    token VARCHAR(255) UNIQUE NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id),
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE
);
```

#### product-service H2

```sql
CREATE TABLE products (
    id UUID PRIMARY KEY,
    sku VARCHAR(50) UNIQUE NOT NULL,
    name VARCHAR(255) NOT NULL,
    unit_price DECIMAL(19,2) NOT NULL,
    stock_quantity INT NOT NULL DEFAULT 0,
    min_stock_level INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE processed_order_ids (
    order_id UUID PRIMARY KEY
);
```

#### inventory-service H2

```sql
CREATE TABLE local_products (
    product_id UUID PRIMARY KEY,
    sku VARCHAR(50) NOT NULL,
    name VARCHAR(255) NOT NULL,
    stock_quantity INT NOT NULL DEFAULT 0
);

CREATE TABLE purchases (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    sku VARCHAR(50) NOT NULL,
    quantity_added INT NOT NULL,
    unit_cost DECIMAL(19,2) NOT NULL,
    purchased_at TIMESTAMP NOT NULL
);
```

#### order-service H2

```sql
CREATE TABLE orders (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE order_line_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    product_id UUID NOT NULL,
    quantity INT NOT NULL
);
```

### Maven Module Structure

```
microservices/
├── pom.xml                          # Parent POM (packaging=pom)
├── shared/
│   └── events/
│       └── pom.xml                  # <packaging>jar</packaging>, no spring-boot-plugin
├── api-gateway/
│   └── pom.xml                      # parent = microservices parent
├── auth-service/
│   └── pom.xml
├── product-service/
│   └── pom.xml
├── inventory-service/
│   └── pom.xml
├── order-service/
│   └── pom.xml
├── notification-service/
│   └── pom.xml
└── docker-compose.yml
```

Parent POM declares `<modules>` for all sub-modules and manages dependency versions via `<dependencyManagement>`. Each service POM declares `shared-events` as a dependency.

### Docker Compose Services

```yaml
services:
  kafka:
    image: bitnami/kafka:3.7
    environment:
      KAFKA_CFG_NODE_ID: 1
      KAFKA_CFG_PROCESS_ROLES: broker,controller
      KAFKA_CFG_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093
      KAFKA_CFG_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092
      KAFKA_CFG_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
      KAFKA_CFG_CONTROLLER_LISTENER_NAMES: CONTROLLER
    healthcheck:
      test: ["CMD", "kafka-topics.sh", "--bootstrap-server", "localhost:9092", "--list"]
      interval: 10s
      timeout: 5s
      retries: 10

  api-gateway:
    build: ./api-gateway
    ports: ["8080:8080"]
    environment:
      JWT_SECRET: ${JWT_SECRET}
    depends_on:
      kafka: { condition: service_healthy }

  auth-service:
    build: ./auth-service
    ports: ["8081:8081"]
    environment:
      JWT_SECRET: ${JWT_SECRET}
    volumes:
      - auth-data:/app/data

  product-service:
    build: ./product-service
    ports: ["8082:8082"]
    depends_on:
      kafka: { condition: service_healthy }
    volumes:
      - product-data:/app/data

  # ... (inventory, order, notification follow same pattern)

volumes:
  auth-data:
  product-data:
  inventory-data:
  order-data:
```

`JWT_SECRET` is the only secret shared between `api-gateway` and `auth-service`. It is injected via a `.env` file at the repository root (not committed to source control).

---

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

### Property 1: Event serialisation round-trip

*For any* valid `KafkaEvent<T>` object (across all payload types), serialising it to JSON and then deserialising it SHALL produce an object equal to the original.

**Validates: Requirements 9.2, 9.3, 9.12**

### Property 2: JWT round-trip — claims preservation

*For any* valid combination of userId (UUID string) and role (USER or ADMIN), generating a JWT and then parsing it SHALL return the same userId and role in the claims, provided the token has not expired.

**Validates: Requirements 1.5, 1.6, 2.1, 2.3, 2.5**

### Property 3: Stock reservation idempotency

*For any* `order.created` event with a given orderId, processing that event multiple times SHALL result in the same final stock quantity as processing it exactly once — i.e., stock is deducted at most once per orderId.

**Validates: Requirements 5.5**

### Property 4: Order saga status idempotency

*For any* `stock.reserved` or `stock.reservation.failed` event with a given orderId, processing that event multiple times SHALL leave the order in the same terminal status (CONFIRMED or FAILED) as processing it exactly once.

**Validates: Requirements 7.8**

### Property 5: Stock reservation correctness

*For any* order containing one or more line items, if all referenced products are active and each product's stockQuantity is greater than or equal to the requested quantity, then processing the `order.created` event SHALL result in a `stock.reserved` event being published and each product's stockQuantity being reduced by exactly the requested quantity.

**Validates: Requirements 5.1, 5.2**

### Property 6: Stock reservation failure correctness

*For any* order where at least one line item references a product with insufficient stock or an inactive product, processing the `order.created` event SHALL result in a `stock.reservation.failed` event being published and no product's stockQuantity being changed.

**Validates: Requirements 5.3**

### Property 7: Low-stock alert threshold

*For any* stock reservation that results in a product's stockQuantity falling strictly below that product's minStockLevel, a `stock.low` event SHALL be published for that product.

**Validates: Requirements 5.4**

### Property 8: Order ownership enforcement

*For any* order and any user who is not the order's owner and does not have the ADMIN role, a `GET /api/orders/{id}` request SHALL return HTTP 403.

**Validates: Requirements 7.7**

---

## Error Handling

### Gateway-Level Errors

| Condition | Response |
|---|---|
| Missing or malformed JWT | HTTP 401 `{"error": "Unauthorized"}` |
| Valid JWT, insufficient role | HTTP 403 `{"error": "Forbidden"}` |
| Downstream service unavailable | HTTP 502 (Spring Cloud Gateway default) |

### Service-Level Errors

All services use a `@RestControllerAdvice` `GlobalExceptionHandler` that maps domain exceptions to HTTP responses:

| Exception | HTTP Status |
|---|---|
| `ResourceNotFoundException` | 404 |
| `DuplicateResourceException` | 409 |
| `InsufficientStockException` | 409 |
| `OptimisticLockingException` | 409 |
| `InvalidCredentialsException` | 401 |
| `TokenExpiredException` | 400 |
| `MethodArgumentNotValidException` | 400 (with field errors) |
| Unhandled `Exception` | 500 |

### Kafka Consumer Error Handling

- All consumers wrap message processing in a `try/catch`.
- On exception, the error is logged at ERROR level with the raw event payload.
- The consumer **does not** rethrow, so the Kafka offset is committed and processing continues.
- This prevents a single bad message from blocking the consumer indefinitely.
- For production hardening (out of scope for this migration), a Dead Letter Topic (DLT) pattern would be added.

### Saga Timeout

Order Service's `SagaTimeoutScheduler` runs every 10 seconds. Any order in PENDING status with `createdAt` older than `saga.timeout-seconds` (default 30) is transitioned to FAILED with reason "Saga timeout". This prevents orders from being stuck in PENDING indefinitely if a downstream Kafka consumer is unavailable.

---

## Testing Strategy

### Unit Tests (per service)

Each service has unit tests covering:
- Service layer business logic (mocked repositories and Kafka producers)
- Controller layer request validation and response shapes (MockMvc)
- JWT generation and parsing (`JwtUtil`)
- Idempotency logic in Kafka consumers

Focus on specific examples and edge cases. Avoid over-testing framework behaviour.

### Property-Based Tests (jqwik)

The project already uses **jqwik** (version 1.8.4) for property-based testing in the monolith. The same library is used across all microservices.

Each property test is configured with `@Property(tries = 100)` and tagged with a comment referencing the design property:

```
// Feature: microservices-kafka-migration, Property N: <property_text>
```

**Property 1 — Event serialisation round-trip** (`shared/events` module tests):
- Generator: arbitrary `KafkaEvent<T>` for each payload type
- Assertion: `deserialise(serialise(event)).equals(event)`

**Property 2 — JWT round-trip** (`auth-service` tests):
- Generator: arbitrary UUID strings for userId, arbitrary role from `{USER, ADMIN}`
- Assertion: parsed claims match generated values

**Property 3 — Stock reservation idempotency** (`product-service` tests):
- Generator: arbitrary product with sufficient stock, arbitrary `order.created` event
- Assertion: processing the event N times yields the same stockQuantity as processing it once

**Property 4 — Order saga status idempotency** (`order-service` tests):
- Generator: arbitrary PENDING order, arbitrary `stock.reserved` or `stock.reservation.failed` event
- Assertion: processing the event N times leaves the order in the same terminal status

**Property 5 — Stock reservation correctness** (`product-service` tests):
- Generator: arbitrary active products with sufficient stock, arbitrary order line items
- Assertion: after processing, each product's stockQuantity is reduced by exactly the requested quantity and `stock.reserved` is published

**Property 6 — Stock reservation failure correctness** (`product-service` tests):
- Generator: arbitrary order where at least one item has insufficient stock or inactive product
- Assertion: no stock quantities change and `stock.reservation.failed` is published

**Property 7 — Low-stock alert threshold** (`product-service` tests):
- Generator: arbitrary product with `minStockLevel > 0`, reservation that brings stock below threshold
- Assertion: `stock.low` event is published for that product

**Property 8 — Order ownership enforcement** (`order-service` tests):
- Generator: arbitrary order with a given userId, arbitrary different userId without ADMIN role
- Assertion: ownership check returns 403 for non-owner non-admin

### Integration Tests

- Docker Compose-based integration test (optional, manual): `docker compose up` and run a smoke-test script that exercises the full order saga end-to-end.
- Each service has a `@SpringBootTest` slice test for the Kafka consumer/producer wiring using an embedded Kafka broker (`spring-kafka-test`).

### Test Configuration

```xml
<!-- In each service pom.xml -->
<dependency>
    <groupId>net.jqwik</groupId>
    <artifactId>jqwik</artifactId>
    <version>1.8.4</version>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka-test</artifactId>
    <scope>test</scope>
</dependency>
```
