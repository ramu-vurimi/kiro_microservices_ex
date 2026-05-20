package com.example.inventory;

import lombok.Data;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
public class PurchaseResponse {
    private UUID id;
    private UUID productId;
    private String sku;
    private String productName;
    private int quantityAdded;
    private BigDecimal unitCost;
    private Instant purchasedAt;
    private int newStockQuantity;

    public static PurchaseResponse from(Purchase p, LocalProduct product) {
        PurchaseResponse r = new PurchaseResponse();
        r.setId(p.getId());
        r.setProductId(p.getProductId());
        r.setSku(p.getSku());
        r.setProductName(product.getName());
        r.setQuantityAdded(p.getQuantityAdded());
        r.setUnitCost(p.getUnitCost());
        r.setPurchasedAt(p.getPurchasedAt());
        r.setNewStockQuantity(product.getStockQuantity());
        return r;
    }
}
