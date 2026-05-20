package com.example.order;

import com.example.events.KafkaEvent;
import com.example.events.OrderConfirmedPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderConfirmedProducer {

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    public void publishOrderConfirmed(OrderConfirmedPayload payload) {
        KafkaEvent<OrderConfirmedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "order.confirmed", Instant.now(), payload);
        kafkaTemplate.send("order.confirmed", payload.getOrderId().toString(), event);
        log.info("Published order.confirmed for orderId={}", payload.getOrderId());
    }
}
