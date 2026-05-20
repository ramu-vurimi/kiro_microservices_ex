package com.example.order;

import com.example.events.KafkaEvent;
import com.example.events.OrderFailedPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderFailedProducer {

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    public void publishOrderFailed(OrderFailedPayload payload) {
        KafkaEvent<OrderFailedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "order.failed", Instant.now(), payload);
        kafkaTemplate.send("order.failed", payload.getOrderId().toString(), event);
        log.warn("Published order.failed for orderId={}", payload.getOrderId());
    }
}
