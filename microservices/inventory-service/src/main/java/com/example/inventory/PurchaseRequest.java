package com.example.inventory;

import jakarta.validation.constraints.*;
import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

@Data
public class PurchaseRequest {
    @NotNull private UUID productId;
    @Min(1) private int quantity;
    @NotNull @DecimalMin("0.01") private BigDecimal unitCost;
}
