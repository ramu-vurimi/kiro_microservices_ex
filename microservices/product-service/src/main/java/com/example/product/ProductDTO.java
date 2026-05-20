package com.example.product;

import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

@Data
public class ProductDTO {
    private UUID id;
    private String sku;
    private String name;
    private BigDecimal unitPrice;
    private int stockQuantity;
    private int minStockLevel;
    private boolean active;
    private Long version;

    public static ProductDTO from(Product p) {
        ProductDTO dto = new ProductDTO();
        dto.setId(p.getId());
        dto.setSku(p.getSku());
        dto.setName(p.getName());
        dto.setUnitPrice(p.getUnitPrice());
        dto.setStockQuantity(p.getStockQuantity());
        dto.setMinStockLevel(p.getMinStockLevel());
        dto.setActive(p.isActive());
        dto.setVersion(p.getVersion());
        return dto;
    }
}
