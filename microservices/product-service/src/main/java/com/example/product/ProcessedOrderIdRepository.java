package com.example.product;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ProcessedOrderIdRepository extends JpaRepository<ProcessedOrderId, UUID> {
}
