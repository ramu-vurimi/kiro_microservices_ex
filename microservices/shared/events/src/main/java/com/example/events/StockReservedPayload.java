package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/** Payload for the {@code stock.reserved} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockReservedPayload {
    private UUID orderId;
    private List<ReservedItem> items;
}
