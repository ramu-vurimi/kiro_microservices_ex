package com.example.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Payload for the {@code stock.purchased} Kafka topic. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockPurchasedPayload {
    private UUID productId;
    private String sku;
    private int quantityAdded;
    private int newStockQuantity;
}
