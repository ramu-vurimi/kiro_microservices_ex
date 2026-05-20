package com.example.order;

import com.example.events.KafkaEvent;
import com.example.events.StockReservationFailedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockReservationFailedConsumer {

    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "stock.reservation.failed", groupId = "order-service")
    public void consume(Object rawMessage) {
        try {
            KafkaEvent<?> rawEvent;
            if (rawMessage instanceof KafkaEvent) {
                rawEvent = (KafkaEvent<?>) rawMessage;
            } else {
                String json = objectMapper.writeValueAsString(rawMessage);
                rawEvent = objectMapper.readValue(json, objectMapper.getTypeFactory()
                        .constructParametricType(KafkaEvent.class, StockReservationFailedPayload.class));
            }
            StockReservationFailedPayload payload = objectMapper.convertValue(rawEvent.getPayload(), StockReservationFailedPayload.class);
            orderService.failOrder(payload.getOrderId(), payload.getReason());
        } catch (Exception e) {
            log.error("Failed to process stock.reservation.failed event: {}", rawMessage, e);
        }
    }
}
