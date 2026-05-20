package com.example.notification;

import com.example.events.KafkaEvent;
import com.example.events.OrderFailedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderFailedConsumer {

    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "order.failed", groupId = "notification-order-failed")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, OrderFailedPayload.class));
            }
            OrderFailedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), OrderFailedPayload.class);
            log.warn("Order failed: orderId={}, userId={}, reason={}", payload.getOrderId(), payload.getUserId(), payload.getReason());
        } catch (Exception e) {
            log.error("Failed to process order.failed event: {}", rawMessage, e);
        }
    }
}
