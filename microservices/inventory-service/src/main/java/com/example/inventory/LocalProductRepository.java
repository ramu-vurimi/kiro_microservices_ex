package com.example.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface LocalProductRepository extends JpaRepository<LocalProduct, UUID> {
}
