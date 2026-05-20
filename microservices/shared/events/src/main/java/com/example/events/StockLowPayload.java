package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Payload for the {@code stock.low} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockLowPayload {
    private UUID productId;
    private String sku;
    private int currentStockQuantity;
}
