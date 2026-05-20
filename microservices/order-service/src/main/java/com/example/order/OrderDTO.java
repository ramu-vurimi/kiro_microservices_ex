package com.example.order;

import lombok.Data;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Data
public class OrderDTO {
    private UUID id;
    private UUID userId;
    private String status;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;
    private List<LineItemDTO> lineItems;

    @Data
    public static class LineItemDTO {
        private UUID productId;
        private int quantity;
    }

    public static OrderDTO from(Order order) {
        OrderDTO dto = new OrderDTO();
        dto.setId(order.getId());
        dto.setUserId(order.getUserId());
        dto.setStatus(order.getStatus().name());
        dto.setFailureReason(order.getFailureReason());
        dto.setCreatedAt(order.getCreatedAt());
        dto.setUpdatedAt(order.getUpdatedAt());
        dto.setLineItems(order.getLineItems().stream().map(item -> {
            LineItemDTO li = new LineItemDTO();
            li.setProductId(item.getProductId());
            li.setQuantity(item.getQuantity());
            return li;
        }).collect(Collectors.toList()));
        return dto;
    }
}
