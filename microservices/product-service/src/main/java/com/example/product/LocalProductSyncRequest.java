package com.example.product;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LocalProductSyncRequest {
    private UUID productId;
    private String sku;
    private String name;
    private int stockQuantity;
}
