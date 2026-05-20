package com.example.notification;

import com.example.events.KafkaEvent;
import com.example.events.OrderConfirmedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderConfirmedConsumer {

    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "order.confirmed", groupId = "notification-order-confirmed")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, OrderConfirmedPayload.class));
            }
            OrderConfirmedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), OrderConfirmedPayload.class);
            log.info("Order confirmed: orderId={}, userId={}", payload.getOrderId(), payload.getUserId());
        } catch (Exception e) {
            log.error("Failed to process order.confirmed event: {}", rawMessage, e);
        }
    }
}
