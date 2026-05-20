# Requirements Document

## Introduction

This document covers the migration of the Shop Inventory Management monolith (Spring Boot 3.2, Java 17) to a choreography-based microservices architecture using Apache Kafka. The monolith at `backend/` is replaced entirely by six independent services under `microservices/`, each with its own H2 database. The Angular 17 frontend continues to communicate with a single entry point — the API Gateway — at `http://localhost:8080`. All services are orchestrated via Docker Compose.

The core business capabilities preserved from the monolith are: user authentication and authorisation, product catalogue management, stock-in (purchases), sales order processing with stock reservation, and operational notifications. The key architectural addition is a choreography-based Saga for the order-to-stock-reservation flow, coordinated entirely through Kafka events with no central orchestrator.

## Glossary

- **API_Gateway**: Spring Cloud Gateway service on port 8080; the sole entry point for all client requests.
- **Auth_Service**: Microservice on port 8081 responsible for user registration, login, JWT issuance, and password management.
- **Product_Service**: Microservice on port 8082 managing the product catalogue and stock levels; participates in the order saga as a stock-reservation handler.
- **Inventory_Service**: Microservice on port 8083 handling stock-in (purchase) operations and purchase history.
- **Order_Service**: Microservice on port 8084 that creates sales orders and drives the order saga as the saga initiator.
- **Notification_Service**: Microservice on port 8085 that consumes Kafka events and logs operational alerts.
- **JWT**: JSON Web Token; a signed bearer token issued by Auth_Service and validated by API_Gateway.
- **Saga**: A choreography-based distributed transaction pattern where each service reacts to Kafka events and emits compensating events on failure; no central orchestrator exists.
- **Kafka**: Apache Kafka message broker used for all asynchronous inter-service communication.
- **Docker_Compose**: Container orchestration tool used to run all services, Kafka, and Zookeeper locally.
- **SKU**: Stock Keeping Unit; a unique alphanumeric identifier for a product.
- **minStockLevel**: The minimum acceptable stock quantity for a product, below which a low-stock alert is emitted.
- **ADMIN**: A user role with full access to all endpoints including purchase history and all orders.
- **USER**: A user role with access to product browsing, placing orders, and viewing own orders.
- **stock.reserved**: Kafka topic published by Product_Service when stock is successfully reserved for an order.
- **stock.reservation.failed**: Kafka topic published by Product_Service when stock cannot be reserved for an order.
- **order.created**: Kafka topic published by Order_Service when a new order is submitted.
- **order.confirmed**: Kafka topic published by Order_Service when an order is confirmed after successful stock reservation.
- **order.failed**: Kafka topic published by Order_Service when an order fails due to stock reservation failure.
- **stock.purchased**: Kafka topic published by Inventory_Service when a stock-in purchase is completed.
- **stock.low**: Kafka topic published by Product_Service when stock falls below minStockLevel after a reservation.

---

## Requirements

### Requirement 1: API Gateway — Routing and JWT Validation

**User Story:** As a frontend developer, I want all HTTP requests to route through a single gateway, so that the Angular app does not need to know individual service addresses.

#### Acceptance Criteria

1. THE API_Gateway SHALL route requests with path prefix `/api/auth/**` to Auth_Service at port 8081.
2. THE API_Gateway SHALL route requests with path prefix `/api/products/**` to Product_Service at port 8082.
3. THE API_Gateway SHALL route requests with path prefix `/api/inventory/**` to Inventory_Service at port 8083.
4. THE API_Gateway SHALL route requests with path prefix `/api/orders/**` to Order_Service at port 8084.
5. WHEN a request carries a `Authorization: Bearer <token>` header, THE API_Gateway SHALL validate the JWT signature and expiry before forwarding the request.
6. WHEN JWT validation succeeds, THE API_Gateway SHALL forward the request with `X-User-Id` and `X-User-Role` headers populated from the token claims.
7. IF a request to a protected route carries an absent, malformed, or expired JWT, THEN THE API_Gateway SHALL return HTTP 401 without forwarding the request to the downstream service.
8. THE API_Gateway SHALL permit unauthenticated requests to `POST /api/auth/login` and `POST /api/auth/register` without JWT validation.
9. THE API_Gateway SHALL listen on port 8080 and accept requests from `http://localhost:4200`.

---

### Requirement 2: Auth Service — User Registration and Login

**User Story:** As a shop user, I want to register an account and log in, so that I can access the system with a JWT.

#### Acceptance Criteria

1. WHEN a `POST /api/auth/register` request is received with a unique username, unique email, and a password of at least 8 characters, THE Auth_Service SHALL create a new user with role USER and return a signed JWT along with the username and role.
2. IF a `POST /api/auth/register` request contains a username or email that already exists, THEN THE Auth_Service SHALL return HTTP 409 with a descriptive error message.
3. WHEN a `POST /api/auth/login` request is received with valid credentials, THE Auth_Service SHALL return a signed JWT, the username, and the role.
4. IF a `POST /api/auth/login` request contains an unrecognised username or an incorrect password, THEN THE Auth_Service SHALL return HTTP 401 with a generic "Invalid username or password" message.
5. THE Auth_Service SHALL sign JWTs using HMAC-SHA256 with a configurable secret key.
6. THE Auth_Service SHALL set JWT expiry to a configurable duration (default 24 hours).
7. THE Auth_Service SHALL store user records in its own H2 database with bcrypt-hashed passwords.
8. THE Auth_Service SHALL enforce unique constraints on both username and email columns.

---

### Requirement 3: Auth Service — Password Management

**User Story:** As a registered user, I want to change or reset my password, so that I can maintain account security.

#### Acceptance Criteria

1. WHEN an authenticated user sends `POST /api/auth/change-password` with the correct current password and a new password of at least 8 characters, THE Auth_Service SHALL update the password hash and return HTTP 200.
2. IF an authenticated user sends `POST /api/auth/change-password` with an incorrect current password, THEN THE Auth_Service SHALL return HTTP 401.
3. WHEN a `POST /api/auth/forgot-password` request is received with a registered email address, THE Auth_Service SHALL generate a single-use reset token valid for 1 hour and return it in the response body.
4. IF a `POST /api/auth/forgot-password` request contains an unregistered email, THEN THE Auth_Service SHALL return HTTP 404.
5. WHEN a `POST /api/auth/reset-password` request is received with a valid, unexpired, unused reset token and a new password of at least 8 characters, THE Auth_Service SHALL update the password hash, mark the token as used, and return HTTP 200.
6. IF a `POST /api/auth/reset-password` request contains an expired or already-used token, THEN THE Auth_Service SHALL return HTTP 400 with a descriptive error message.

---

### Requirement 4: Product Service — Product Catalogue Management

**User Story:** As an ADMIN, I want to create, update, and manage products, so that the catalogue reflects current inventory offerings.

#### Acceptance Criteria

1. WHEN an ADMIN sends `POST /api/products` with a unique SKU, name, unit price greater than zero, and initial stock quantity of zero or more, THE Product_Service SHALL persist the product and return HTTP 201 with the created product.
2. IF a `POST /api/products` request contains a SKU that already exists, THEN THE Product_Service SHALL return HTTP 409.
3. WHEN an ADMIN sends `PUT /api/products/{id}` with valid fields, THE Product_Service SHALL update the product and return the updated product.
4. WHEN an ADMIN sends `PATCH /api/products/{id}/toggle-active`, THE Product_Service SHALL toggle the product's active flag and return the updated product.
5. THE Product_Service SHALL return HTTP 404 when a product with the requested ID does not exist.
6. WHEN `GET /api/products` is requested, THE Product_Service SHALL return all products ordered by name ascending.
7. WHEN `GET /api/products/{id}` is requested, THE Product_Service SHALL return the product with the matching ID.
8. THE Product_Service SHALL enforce optimistic locking using a version field to prevent concurrent update conflicts.
9. IF a concurrent update conflict is detected, THEN THE Product_Service SHALL return HTTP 409 with a message indicating the conflict.

---

### Requirement 5: Product Service — Stock Reservation Saga Participant

**User Story:** As the system, I want Product_Service to react to order events and reserve or reject stock, so that the order saga can complete or compensate atomically.

#### Acceptance Criteria

1. WHEN Product_Service consumes an `order.created` event, THE Product_Service SHALL attempt to deduct the reserved quantity from stockQuantity for each line item in the order.
2. IF all line items in an `order.created` event have sufficient stock and all products are active, THEN THE Product_Service SHALL publish a `stock.reserved` event containing the orderId and reserved quantities.
3. IF any line item in an `order.created` event has insufficient stock or references an inactive product, THEN THE Product_Service SHALL publish a `stock.reservation.failed` event containing the orderId and the reason for failure.
4. WHEN Product_Service publishes a `stock.reserved` event and the resulting stockQuantity for any product falls below that product's minStockLevel, THE Product_Service SHALL also publish a `stock.low` event containing the productId, SKU, and current stockQuantity.
5. THE Product_Service SHALL process `order.created` events idempotently, so that redelivered events with the same orderId do not cause duplicate stock deductions.

---

### Requirement 6: Inventory Service — Stock Purchases

**User Story:** As an ADMIN, I want to record stock-in purchases, so that product stock levels are replenished and a purchase history is maintained.

#### Acceptance Criteria

1. WHEN an ADMIN sends `POST /api/inventory/purchase` with a valid productId, a quantity greater than zero, and a unit cost greater than zero, THE Inventory_Service SHALL increment the product's stockQuantity by the given quantity, persist a purchase record, and return the updated product.
2. IF a `POST /api/inventory/purchase` request references a productId that does not exist in Inventory_Service's local product data, THEN THE Inventory_Service SHALL return HTTP 404.
3. IF a `POST /api/inventory/purchase` request contains a quantity of zero or less, THEN THE Inventory_Service SHALL return HTTP 400.
4. WHEN a purchase is successfully recorded, THE Inventory_Service SHALL publish a `stock.purchased` event containing the productId, SKU, quantity added, and new stockQuantity.
5. WHEN an ADMIN sends `GET /api/inventory/purchases`, THE Inventory_Service SHALL return all purchase records ordered by purchasedAt descending.
6. THE Inventory_Service SHALL maintain its own local copy of product data (productId, SKU, name) sufficient to enrich purchase history responses without calling Product_Service synchronously.

---

### Requirement 7: Order Service — Order Creation and Saga Coordination

**User Story:** As a USER, I want to place a sales order, so that products are reserved and my order is confirmed or rejected.

#### Acceptance Criteria

1. WHEN a USER sends `POST /api/orders` with one or more line items each containing a valid productId and a quantity greater than zero, THE Order_Service SHALL persist the order with status PENDING and publish an `order.created` event containing the orderId, userId, and line items.
2. WHEN Order_Service consumes a `stock.reserved` event matching a PENDING order, THE Order_Service SHALL update the order status to CONFIRMED and publish an `order.confirmed` event containing the orderId and userId.
3. WHEN Order_Service consumes a `stock.reservation.failed` event matching a PENDING order, THE Order_Service SHALL update the order status to FAILED and publish an `order.failed` event containing the orderId, userId, and failure reason.
4. WHEN a USER sends `GET /api/orders/my-orders`, THE Order_Service SHALL return all orders belonging to the authenticated user ordered by createdAt descending.
5. WHEN an ADMIN sends `GET /api/orders`, THE Order_Service SHALL return all orders ordered by createdAt descending.
6. WHEN `GET /api/orders/{id}` is requested by the owning USER or any ADMIN, THE Order_Service SHALL return the order with the matching ID.
7. IF `GET /api/orders/{id}` is requested by a USER who does not own the order, THEN THE Order_Service SHALL return HTTP 403.
8. THE Order_Service SHALL process `stock.reserved` and `stock.reservation.failed` events idempotently, so that redelivered events do not cause duplicate status transitions.
9. IF an `order.created` event receives no saga response within a configurable timeout (default 30 seconds), THEN THE Order_Service SHALL update the order status to FAILED with reason "Saga timeout".

---

### Requirement 8: Notification Service — Event-Driven Alerts

**User Story:** As an operator, I want the system to log alerts for key business events, so that I have an audit trail of orders, stock changes, and low-stock conditions.

#### Acceptance Criteria

1. WHEN Notification_Service consumes an `order.confirmed` event, THE Notification_Service SHALL log an INFO-level message containing the orderId and userId.
2. WHEN Notification_Service consumes an `order.failed` event, THE Notification_Service SHALL log a WARN-level message containing the orderId, userId, and failure reason.
3. WHEN Notification_Service consumes a `stock.purchased` event, THE Notification_Service SHALL log an INFO-level message containing the productId, SKU, quantity added, and new stockQuantity.
4. WHEN Notification_Service consumes a `stock.low` event, THE Notification_Service SHALL log a WARN-level message containing the productId, SKU, and current stockQuantity.
5. THE Notification_Service SHALL consume each Kafka topic using a dedicated consumer group so that messages are not shared with other consumers.
6. IF Notification_Service fails to process an event, THEN THE Notification_Service SHALL log an ERROR-level message with the event payload and continue processing subsequent events without stopping.

---

### Requirement 9: Kafka Topics and Event Schema

**User Story:** As a developer, I want all Kafka events to follow a consistent schema, so that producers and consumers can be developed and tested independently.

#### Acceptance Criteria

1. THE system SHALL use the following Kafka topics: `order.created`, `stock.reserved`, `stock.reservation.failed`, `order.confirmed`, `order.failed`, `stock.purchased`, `stock.low`.
2. THE system SHALL serialise all Kafka event payloads as JSON.
3. THE Event_Schema SHALL include an `eventId` (UUID), `eventType` (string), `occurredAt` (ISO-8601 timestamp), and a `payload` object in every event message.
4. THE `order.created` payload SHALL contain: `orderId`, `userId`, and `items` (array of `{ productId, quantity }`).
5. THE `stock.reserved` payload SHALL contain: `orderId` and `items` (array of `{ productId, reservedQuantity }`).
6. THE `stock.reservation.failed` payload SHALL contain: `orderId` and `reason` (string).
7. THE `order.confirmed` payload SHALL contain: `orderId` and `userId`.
8. THE `order.failed` payload SHALL contain: `orderId`, `userId`, and `reason` (string).
9. THE `stock.purchased` payload SHALL contain: `productId`, `sku`, `quantityAdded`, and `newStockQuantity`.
10. THE `stock.low` payload SHALL contain: `productId`, `sku`, and `currentStockQuantity`.
11. THE Event_Schema SHALL be defined as a shared Java library under `microservices/shared/events` and imported by all producer and consumer services.
12. FOR ALL valid event objects, serialising then deserialising SHALL produce an object equal to the original (round-trip property).

---

### Requirement 10: Per-Service Databases

**User Story:** As an architect, I want each service to own its own database, so that services are independently deployable and there is no shared schema coupling.

#### Acceptance Criteria

1. THE Auth_Service SHALL use a dedicated H2 database storing only user and password-reset-token data.
2. THE Product_Service SHALL use a dedicated H2 database storing only product catalogue and stock data.
3. THE Inventory_Service SHALL use a dedicated H2 database storing purchase records and a local product reference table.
4. THE Order_Service SHALL use a dedicated H2 database storing order records and order line items.
5. THE Notification_Service SHALL NOT use a persistent database; it SHALL operate statelessly.
6. THE system SHALL NOT allow any service to read from or write to another service's database directly.

---

### Requirement 11: Docker Compose Deployment

**User Story:** As a developer, I want to start the entire system with a single command, so that local development and testing are straightforward.

#### Acceptance Criteria

1. THE Docker_Compose configuration SHALL define services for: Zookeeper, Kafka, API_Gateway, Auth_Service, Product_Service, Inventory_Service, Order_Service, and Notification_Service.
2. WHEN `docker compose up` is executed from the repository root, THE Docker_Compose configuration SHALL start all services in dependency order, with Kafka ready before any application service starts.
3. THE Docker_Compose configuration SHALL expose API_Gateway on host port 8080, Auth_Service on 8081, Product_Service on 8082, Inventory_Service on 8083, Order_Service on 8084, and Notification_Service on 8085.
4. THE Docker_Compose configuration SHALL define a health check for Kafka so that application services wait until Kafka is accepting connections before starting.
5. THE Docker_Compose configuration SHALL mount H2 database files to named volumes so that data persists across container restarts.
6. THE Docker_Compose configuration SHALL configure all services to connect to Kafka using the internal Docker network hostname.

---

### Requirement 12: Frontend Compatibility

**User Story:** As a frontend developer, I want the Angular app to work against the new microservices without code changes beyond the API base URL, so that the migration is transparent to the UI.

#### Acceptance Criteria

1. THE API_Gateway SHALL expose the same REST API paths that the monolith exposed, so that the Angular frontend requires no route changes.
2. THE API_Gateway SHALL return the same JSON response shapes for authentication, product, inventory, and order endpoints as the monolith.
3. THE API_Gateway SHALL include CORS headers permitting requests from `http://localhost:4200`.
4. WHILE the Angular frontend is running, THE API_Gateway SHALL accept the `Authorization: Bearer <token>` header format that the existing Angular `HttpInterceptor` attaches to requests.

---

### Requirement 13: Security — Role-Based Access Control

**User Story:** As a system administrator, I want role-based access control enforced consistently, so that USERs cannot perform ADMIN-only operations.

#### Acceptance Criteria

1. THE API_Gateway SHALL enforce that endpoints `POST /api/products`, `PUT /api/products/**`, `PATCH /api/products/**/toggle-active`, `POST /api/inventory/purchase`, and `GET /api/inventory/purchases` require the ADMIN role.
2. THE API_Gateway SHALL enforce that `POST /api/orders` and `GET /api/orders/my-orders` require at minimum the USER role.
3. THE API_Gateway SHALL enforce that `GET /api/orders` (all orders) requires the ADMIN role.
4. IF a request carries a valid JWT but the role claim is insufficient for the requested endpoint, THEN THE API_Gateway SHALL return HTTP 403.
5. THE downstream services SHALL trust the `X-User-Id` and `X-User-Role` headers forwarded by API_Gateway and SHALL NOT perform independent JWT validation.
