package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Payload for the {@code stock.reservation.failed} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockReservationFailedPayload {
    private UUID orderId;
    private String reason;
}
