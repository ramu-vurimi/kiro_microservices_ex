package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/** Payload for the {@code order.created} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderCreatedPayload {
    private UUID orderId;
    private UUID userId;
    private List<OrderItem> items;
}
