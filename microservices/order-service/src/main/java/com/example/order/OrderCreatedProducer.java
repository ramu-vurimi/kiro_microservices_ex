package com.example.order;

import com.example.events.KafkaEvent;
import com.example.events.OrderCreatedPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCreatedProducer {

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    public void publishOrderCreated(OrderCreatedPayload payload) {
        KafkaEvent<OrderCreatedPayload> event = new KafkaEvent<>(
                UUID.randomUUID(), "order.created", Instant.now(), payload);
        kafkaTemplate.send("order.created", payload.getOrderId().toString(), event);
        log.info("Published order.created for orderId={}", payload.getOrderId());
    }
}
