package com.example.inventory;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping("/purchase")
    public ResponseEntity<PurchaseResponse> purchase(@Valid @RequestBody PurchaseRequest req) {
        return ResponseEntity.ok(inventoryService.purchase(req));
    }

    @GetMapping("/purchases")
    public ResponseEntity<List<Purchase>> getPurchases() {
        return ResponseEntity.ok(inventoryService.getPurchases());
    }

    /**
     * Internal endpoint — not exposed through the API Gateway.
     * Called by product-service after creating a product to sync local product data.
     */
    @PostMapping("/products/sync")
    public ResponseEntity<Void> syncProduct(@RequestBody LocalProduct syncRequest) {
        inventoryService.syncProduct(syncRequest);
        return ResponseEntity.ok().build();
    }
}
