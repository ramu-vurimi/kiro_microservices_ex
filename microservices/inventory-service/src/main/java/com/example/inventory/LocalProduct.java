package com.example.inventory;

import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "local_products")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LocalProduct {
    @Id
    @Column(name = "product_id")
    private UUID productId;

    @Column(nullable = false, length = 50)
    private String sku;

    @Column(nullable = false)
    private String name;

    @Column(name = "stock_quantity", nullable = false)
    @Builder.Default
    private int stockQuantity = 0;
}
