package com.example.inventory;

import com.example.events.StockPurchasedPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final LocalProductRepository localProductRepository;
    private final PurchaseRepository purchaseRepository;
    private final StockPurchasedProducer stockPurchasedProducer;

    @Transactional
    public PurchaseResponse purchase(PurchaseRequest req) {
        LocalProduct product = localProductRepository.findById(req.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + req.getProductId()));

        if (req.getQuantity() <= 0) {
            throw new InvalidRequestException("Quantity must be greater than zero");
        }

        product.setStockQuantity(product.getStockQuantity() + req.getQuantity());
        localProductRepository.save(product);

        Purchase purchase = Purchase.builder()
                .productId(product.getProductId())
                .sku(product.getSku())
                .quantityAdded(req.getQuantity())
                .unitCost(req.getUnitCost())
                .purchasedAt(Instant.now())
                .build();
        purchase = purchaseRepository.save(purchase);

        stockPurchasedProducer.publishStockPurchased(new StockPurchasedPayload(
                product.getProductId(),
                product.getSku(),
                req.getQuantity(),
                product.getStockQuantity()
        ));

        log.info("Purchase recorded: productId={}, quantity={}", product.getProductId(), req.getQuantity());
        return PurchaseResponse.from(purchase, product);
    }

    @Transactional(readOnly = true)
    public List<Purchase> getPurchases() {
        return purchaseRepository.findAllByOrderByPurchasedAtDesc();
    }

    @Transactional
    public void syncProduct(LocalProduct syncRequest) {
        LocalProduct existing = localProductRepository.findById(syncRequest.getProductId()).orElse(null);
        if (existing == null) {
            localProductRepository.save(syncRequest);
            log.info("Synced new product: productId={}, sku={}", syncRequest.getProductId(), syncRequest.getSku());
        } else {
            existing.setSku(syncRequest.getSku());
            existing.setName(syncRequest.getName());
            localProductRepository.save(existing);
            log.info("Updated synced product: productId={}", syncRequest.getProductId());
        }
    }
}
