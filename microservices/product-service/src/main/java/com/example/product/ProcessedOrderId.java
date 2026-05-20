package com.example.product;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "processed_order_ids")
public class ProcessedOrderId {
    @Id
    private UUID orderId;

    public ProcessedOrderId() {}
    public ProcessedOrderId(UUID orderId) { this.orderId = orderId; }
    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID orderId) { this.orderId = orderId; }
}
