package com.example.order;

import com.example.events.KafkaEvent;
import com.example.events.StockReservedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockReservedConsumer {

    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "stock.reserved", groupId = "order-service")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, StockReservedPayload.class));
            }
            StockReservedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), StockReservedPayload.class);
            orderService.confirmOrder(payload.getOrderId());
        } catch (Exception e) {
            log.error("Failed to process stock.reserved event: {}", rawMessage, e);
        }
    }
}
