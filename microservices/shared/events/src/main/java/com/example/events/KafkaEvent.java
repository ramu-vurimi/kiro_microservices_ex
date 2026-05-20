package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Generic Kafka event envelope.
 * Every message published to any Kafka topic is wrapped in this envelope.
 *
 * <p>Serialisation relies on {@code JavaTimeModule} being registered on the
 * {@code ObjectMapper} (Spring Boot auto-configures this; tests must register
 * it explicitly). Configure the mapper with
 * {@code WRITE_DATES_AS_TIMESTAMPS=false} to get ISO-8601 strings, or leave
 * the default (numeric epoch seconds) for compact wire format.
 *
 * @param <T> the payload type
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KafkaEvent<T> {

    private UUID eventId;
    private String eventType;

    /**
     * Timestamp of when the event occurred.
     * Serialised/deserialised by Jackson's {@code JavaTimeModule}.
     */
    private Instant occurredAt;

    private T payload;

    /**
     * Convenience factory — generates a random eventId and sets occurredAt to now.
     */
    public static <T> KafkaEvent<T> of(String eventType, T payload) {
        return new KafkaEvent<>(UUID.randomUUID(), eventType, Instant.now(), payload);
    }
}
