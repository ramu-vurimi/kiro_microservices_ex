package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Payload for the {@code order.confirmed} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderConfirmedPayload {
    private UUID orderId;
    private UUID userId;
}
