package com.example.inventory;

import com.example.events.KafkaEvent;
import com.example.events.StockPurchasedPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockPurchasedProducer {

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    public void publishStockPurchased(StockPurchasedPayload payload) {
        KafkaEvent<StockPurchasedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "stock.purchased", Instant.now(), payload);
        kafkaTemplate.send("stock.purchased", payload.getProductId().toString(), event);
        log.info("Published stock.purchased for productId={}, sku={}", payload.getProductId(), payload.getSku());
    }
}
