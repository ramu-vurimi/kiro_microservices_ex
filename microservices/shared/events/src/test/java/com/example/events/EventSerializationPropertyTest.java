package com.example.events;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.NotBlank;
import net.jqwik.api.constraints.Size;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feature: microservices-kafka-migration
 * Property 1: Event serialisation round-trip
 *
 * For any valid KafkaEvent<T> object (across all payload types),
 * serialising it to JSON and then deserialising it SHALL produce
 * an object equal to the original.
 *
 * Validates: Requirements 9.2, 9.3, 9.12
 */
class EventSerializationPropertyTest {

    private final ObjectMapper objectMapper;

    EventSerializationPropertyTest() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        // Write Instant as ISO-8601 string (preserves full nanosecond precision on round-trip)
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    // ─── UUID arbitrary ──────────────────────────────────────────────────────

    @Provide
    Arbitrary<UUID> uuids() {
        return Arbitraries.create(UUID::randomUUID);
    }

    // ─── OrderCreatedPayload ─────────────────────────────────────────────────

    @Property(tries = 100)
    void orderCreatedPayload_roundTrip(
            @ForAll("uuids") UUID orderId,
            @ForAll("uuids") UUID userId,
            @ForAll @Size(min = 1, max = 5) List<@From("orderItems") OrderItem> items
    ) throws Exception {
        // Feature: microservices-kafka-migration, Property 1: Event serialisation round-trip
        var payload = new OrderCreatedPayload(orderId, userId, items);
        var event = KafkaEvent.of("order.created", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<OrderCreatedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getEventId()).isEqualTo(event.getEventId());
        assertThat(deserialized.getEventType()).isEqualTo(event.getEventType());
        assertThat(deserialized.getOccurredAt()).isEqualTo(event.getOccurredAt());
        assertThat(deserialized.getPayload().getOrderId()).isEqualTo(orderId);
        assertThat(deserialized.getPayload().getUserId()).isEqualTo(userId);
        assertThat(deserialized.getPayload().getItems()).isEqualTo(items);
    }

    @Provide
    Arbitrary<OrderItem> orderItems() {
        return Combinators.combine(
                Arbitraries.create(UUID::randomUUID),
                Arbitraries.integers().between(1, 100)
        ).as(OrderItem::new);
    }

    // ─── StockReservedPayload ────────────────────────────────────────────────

    @Property(tries = 100)
    void stockReservedPayload_roundTrip(
            @ForAll("uuids") UUID orderId,
            @ForAll @Size(min = 1, max = 5) List<@From("reservedItems") ReservedItem> items
    ) throws Exception {
        var payload = new StockReservedPayload(orderId, items);
        var event = KafkaEvent.of("stock.reserved", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<StockReservedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload().getOrderId()).isEqualTo(orderId);
        assertThat(deserialized.getPayload().getItems()).isEqualTo(items);
    }

    @Provide
    Arbitrary<ReservedItem> reservedItems() {
        return Combinators.combine(
                Arbitraries.create(UUID::randomUUID),
                Arbitraries.integers().between(1, 100)
        ).as(ReservedItem::new);
    }

    // ─── StockReservationFailedPayload ───────────────────────────────────────

    @Property(tries = 100)
    void stockReservationFailedPayload_roundTrip(
            @ForAll("uuids") UUID orderId,
            @ForAll @NotBlank String reason
    ) throws Exception {
        var payload = new StockReservationFailedPayload(orderId, reason);
        var event = KafkaEvent.of("stock.reservation.failed", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<StockReservationFailedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload().getOrderId()).isEqualTo(orderId);
        assertThat(deserialized.getPayload().getReason()).isEqualTo(reason);
    }

    // ─── OrderConfirmedPayload ───────────────────────────────────────────────

    @Property(tries = 100)
    void orderConfirmedPayload_roundTrip(
            @ForAll("uuids") UUID orderId,
            @ForAll("uuids") UUID userId
    ) throws Exception {
        var payload = new OrderConfirmedPayload(orderId, userId);
        var event = KafkaEvent.of("order.confirmed", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<OrderConfirmedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload().getOrderId()).isEqualTo(orderId);
        assertThat(deserialized.getPayload().getUserId()).isEqualTo(userId);
    }

    // ─── OrderFailedPayload ──────────────────────────────────────────────────

    @Property(tries = 100)
    void orderFailedPayload_roundTrip(
            @ForAll("uuids") UUID orderId,
            @ForAll("uuids") UUID userId,
            @ForAll @NotBlank String reason
    ) throws Exception {
        var payload = new OrderFailedPayload(orderId, userId, reason);
        var event = KafkaEvent.of("order.failed", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<OrderFailedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload().getOrderId()).isEqualTo(orderId);
        assertThat(deserialized.getPayload().getUserId()).isEqualTo(userId);
        assertThat(deserialized.getPayload().getReason()).isEqualTo(reason);
    }

    // ─── StockPurchasedPayload ───────────────────────────────────────────────

    @Property(tries = 100)
    void stockPurchasedPayload_roundTrip(
            @ForAll("uuids") UUID productId,
            @ForAll @NotBlank String sku,
            @ForAll @IntRange(min = 1, max = 1000) int quantityAdded,
            @ForAll @IntRange(min = 0, max = 10000) int newStockQuantity
    ) throws Exception {
        var payload = new StockPurchasedPayload(productId, sku, quantityAdded, newStockQuantity);
        var event = KafkaEvent.of("stock.purchased", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<StockPurchasedPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload()).isEqualTo(payload);
    }

    // ─── StockLowPayload ─────────────────────────────────────────────────────

    @Property(tries = 100)
    void stockLowPayload_roundTrip(
            @ForAll("uuids") UUID productId,
            @ForAll @NotBlank String sku,
            @ForAll @IntRange(min = 0, max = 100) int currentStockQuantity
    ) throws Exception {
        var payload = new StockLowPayload(productId, sku, currentStockQuantity);
        var event = KafkaEvent.of("stock.low", payload);

        String json = objectMapper.writeValueAsString(event);
        KafkaEvent<StockLowPayload> deserialized = objectMapper.readValue(
                json, new TypeReference<>() {});

        assertThat(deserialized.getPayload()).isEqualTo(payload);
    }
}
