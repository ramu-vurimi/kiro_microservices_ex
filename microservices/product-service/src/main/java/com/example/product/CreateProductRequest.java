package com.example.product;

import jakarta.validation.constraints.*;
import lombok.Data;
import java.math.BigDecimal;

@Data
public class CreateProductRequest {
    @NotBlank private String sku;
    @NotBlank private String name;
    @NotNull @DecimalMin("0.01") private BigDecimal unitPrice;
    @Min(0) private int stockQuantity;
    @Min(0) private int minStockLevel;
}
