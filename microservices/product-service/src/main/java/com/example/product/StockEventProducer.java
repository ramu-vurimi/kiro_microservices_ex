package com.example.product;

import com.example.events.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockEventProducer {

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    public void publishStockReserved(StockReservedPayload payload) {
        KafkaEvent<StockReservedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "stock.reserved", Instant.now(), payload);
        kafkaTemplate.send("stock.reserved", payload.getOrderId().toString(), event);
        log.info("Published stock.reserved for orderId={}", payload.getOrderId());
    }

    public void publishStockReservationFailed(StockReservationFailedPayload payload) {
        KafkaEvent<StockReservationFailedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "stock.reservation.failed", Instant.now(), payload);
        kafkaTemplate.send("stock.reservation.failed", payload.getOrderId().toString(), event);
        log.info("Published stock.reservation.failed for orderId={}", payload.getOrderId());
    }

    public void publishStockLow(StockLowPayload payload) {
        KafkaEvent<StockLowPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "stock.low", Instant.now(), payload);
        kafkaTemplate.send("stock.low", payload.getProductId().toString(), event);
        log.warn("Published stock.low for productId={}, sku={}", payload.getProductId(), payload.getSku());
    }
}
