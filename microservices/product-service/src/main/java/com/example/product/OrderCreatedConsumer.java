package com.example.product;

import com.example.events.KafkaEvent;
import com.example.events.OrderCreatedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCreatedConsumer {

    private final ProductService productService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "order.created", groupId = "product-service")
    public void consume(Object rawMessage) {
        try {
            // Deserialize the payload
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, OrderCreatedPayload.class));
            }
            OrderCreatedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), OrderCreatedPayload.class);
            productService.reserveStock(payload);
        } catch (Exception e) {
            log.error("Failed to process order.created event: {}", rawMessage, e);
        }
    }
}
