package com.example.order;

import com.example.events.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderLineItemRepository orderLineItemRepository;
    private final OrderCreatedProducer orderCreatedProducer;
    private final OrderConfirmedProducer orderConfirmedProducer;
    private final OrderFailedProducer orderFailedProducer;

    @Value("${saga.timeout-seconds:30}")
    private long sagaTimeoutSeconds;

    @Transactional
    public OrderDTO createOrder(CreateOrderRequest req, UUID userId) {
        Instant now = Instant.now();
        Order order = Order.builder()
                .userId(userId)
                .status(OrderStatus.PENDING)
                .createdAt(now)
                .updatedAt(now)
                .build();
        order = orderRepository.save(order);

        for (CreateOrderRequest.OrderLineItemRequest itemReq : req.getItems()) {
            OrderLineItem lineItem = OrderLineItem.builder()
                    .order(order)
                    .productId(itemReq.getProductId())
                    .quantity(itemReq.getQuantity())
                    .build();
            orderLineItemRepository.save(lineItem);
            order.getLineItems().add(lineItem);
        }

        List<OrderItem> kafkaItems = req.getItems().stream()
                .map(i -> new OrderItem(i.getProductId(), i.getQuantity()))
                .collect(Collectors.toList());
        orderCreatedProducer.publishOrderCreated(new OrderCreatedPayload(order.getId(), userId, kafkaItems));

        log.info("Created order orderId={}, userId={}", order.getId(), userId);
        return OrderDTO.from(order);
    }

    @Transactional
    public void confirmOrder(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (order.getStatus() != OrderStatus.PENDING) {
            log.info("Skipping confirmOrder for non-PENDING order orderId={}, status={}", orderId, order.getStatus());
            return;
        }
        order.setStatus(OrderStatus.CONFIRMED);
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);
        orderConfirmedProducer.publishOrderConfirmed(new OrderConfirmedPayload(orderId, order.getUserId()));
        log.info("Order confirmed orderId={}", orderId);
    }

    @Transactional
    public void failOrder(UUID orderId, String reason) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (order.getStatus() != OrderStatus.PENDING) {
            log.info("Skipping failOrder for non-PENDING order orderId={}, status={}", orderId, order.getStatus());
            return;
        }
        order.setStatus(OrderStatus.FAILED);
        order.setFailureReason(reason);
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);
        orderFailedProducer.publishOrderFailed(new OrderFailedPayload(orderId, order.getUserId(), reason));
        log.info("Order failed orderId={}, reason={}", orderId, reason);
    }

    @Transactional(readOnly = true)
    public List<OrderDTO> getMyOrders(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderDTO::from)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<OrderDTO> getAllOrders() {
        return orderRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(OrderDTO::from)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OrderDTO getOrderById(UUID id, UUID requestingUserId, String requestingRole) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        if (!"ADMIN".equals(requestingRole) && !order.getUserId().equals(requestingUserId)) {
            throw new ForbiddenException("Access denied to order: " + id);
        }
        return OrderDTO.from(order);
    }

    @Scheduled(fixedDelay = 10000)
    @Transactional
    public void timeoutPendingOrders() {
        Instant cutoff = Instant.now().minusSeconds(sagaTimeoutSeconds);
        List<Order> timedOut = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING, cutoff);
        for (Order order : timedOut) {
            log.warn("Timing out PENDING order orderId={}", order.getId());
            failOrder(order.getId(), "Saga timeout");
        }
    }
}
