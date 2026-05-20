package com.example.notification;

import com.example.events.KafkaEvent;
import com.example.events.StockPurchasedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockPurchasedConsumer {

    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "stock.purchased", groupId = "notification-stock-purchased")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, StockPurchasedPayload.class));
            }
            StockPurchasedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), StockPurchasedPayload.class);
            log.info("Stock purchased: productId={}, sku={}, quantityAdded={}, newStockQuantity={}",
                    payload.getProductId(), payload.getSku(), payload.getQuantityAdded(), payload.getNewStockQuantity());
        } catch (Exception e) {
            log.error("Failed to process stock.purchased event: {}", rawMessage, e);
        }
    }
}
