package com.example.notification;

import com.example.events.KafkaEvent;
import com.example.events.StockLowPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockLowConsumer {

    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "stock.low", groupId = "notification-stock-low")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, StockLowPayload.class));
            }
            StockLowPayload payload = objectMapper.convertValue(rawEvent.getPayload(), StockLowPayload.class);
            log.warn("Low stock alert: productId={}, sku={}, currentStockQuantity={}",
                    payload.getProductId(), payload.getSku(), payload.getCurrentStockQuantity());
        } catch (Exception e) {
            log.error("Failed to process stock.low event: {}", rawMessage, e);
        }
    }
}
