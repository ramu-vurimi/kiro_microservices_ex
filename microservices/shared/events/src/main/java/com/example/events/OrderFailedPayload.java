package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Payload for the {@code order.failed} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderFailedPayload {
    private UUID orderId;
    private UUID userId;
    private String reason;
}
