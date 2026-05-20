package com.example.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import java.util.List;
import java.util.UUID;

@Data
public class CreateOrderRequest {
    @NotEmpty @Valid
    private List<OrderLineItemRequest> items;

    @Data
    public static class OrderLineItemRequest {
        @NotNull private UUID productId;
        @Min(1) private int quantity;
    }
}
