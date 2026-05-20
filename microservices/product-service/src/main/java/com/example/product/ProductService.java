package com.example.product;

import com.example.events.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final ProcessedOrderIdRepository processedOrderIdRepository;
    private final StockEventProducer stockEventProducer;
    private final RestTemplate restTemplate;

    @Transactional
    public ProductDTO createProduct(CreateProductRequest req) {
        if (productRepository.findBySkuIgnoreCase(req.getSku()).isPresent()) {
            throw new DuplicateResourceException("Product with SKU already exists: " + req.getSku());
        }
        Product product = Product.builder()
                .sku(req.getSku())
                .name(req.getName())
                .unitPrice(req.getUnitPrice())
                .stockQuantity(req.getStockQuantity())
                .minStockLevel(req.getMinStockLevel())
                .active(true)
                .build();
        product = productRepository.save(product);

        // Sync to inventory-service
        try {
            restTemplate.postForEntity(
                "http://inventory-service:8083/api/inventory/products/sync",
                new LocalProductSyncRequest(product.getId(), product.getSku(), product.getName(), product.getStockQuantity()),
                Void.class
            );
        } catch (Exception e) {
            log.warn("Failed to sync product to inventory-service: {}", e.getMessage());
        }

        return ProductDTO.from(product);
    }

    @Transactional
    public ProductDTO updateProduct(UUID id, UpdateProductRequest req) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + id));
        try {
            product.setName(req.getName());
            product.setUnitPrice(req.getUnitPrice());
            product.setMinStockLevel(req.getMinStockLevel());
            product = productRepository.save(product);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new OptimisticLockingException("Concurrent update conflict for product: " + id);
        }
        return ProductDTO.from(product);
    }

    @Transactional
    public ProductDTO toggleActive(UUID id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + id));
        product.setActive(!product.isActive());
        product = productRepository.save(product);
        return ProductDTO.from(product);
    }

    @Transactional(readOnly = true)
    public List<ProductDTO> getAll() {
        return productRepository.findAllByOrderByNameAsc().stream()
                .map(ProductDTO::from)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ProductDTO getById(UUID id) {
        return productRepository.findById(id)
                .map(ProductDTO::from)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + id));
    }

    @Transactional
    public void reserveStock(OrderCreatedPayload payload) {
        UUID orderId = payload.getOrderId();

        // Idempotency check
        if (processedOrderIdRepository.existsById(orderId)) {
            log.info("Skipping duplicate order.created event for orderId={}", orderId);
            return;
        }

        List<Product> productsToUpdate = new ArrayList<>();
        for (OrderItem item : payload.getItems()) {
            Product product = productRepository.findById(item.getProductId())
                    .orElse(null);
            if (product == null || !product.isActive()) {
                String reason = product == null
                        ? "Product not found: " + item.getProductId()
                        : "Product is inactive: " + item.getProductId();
                log.warn("Stock reservation failed for orderId={}: {}", orderId, reason);
                stockEventProducer.publishStockReservationFailed(
                        new StockReservationFailedPayload(orderId, reason));
                return;
            }
            if (product.getStockQuantity() < item.getQuantity()) {
                String reason = "Insufficient stock for product " + product.getSku()
                        + ": requested=" + item.getQuantity()
                        + ", available=" + product.getStockQuantity();
                log.warn("Stock reservation failed for orderId={}: {}", orderId, reason);
                stockEventProducer.publishStockReservationFailed(
                        new StockReservationFailedPayload(orderId, reason));
                return;
            }
            productsToUpdate.add(product);
        }

        // All items valid — deduct stock
        List<ReservedItem> reservedItems = new ArrayList<>();
        for (int i = 0; i < payload.getItems().size(); i++) {
            OrderItem item = payload.getItems().get(i);
            Product product = productsToUpdate.get(i);
            product.setStockQuantity(product.getStockQuantity() - item.getQuantity());
            productRepository.save(product);
            reservedItems.add(new ReservedItem(item.getProductId(), item.getQuantity()));

            // Check low stock
            if (product.getMinStockLevel() > 0 && product.getStockQuantity() < product.getMinStockLevel()) {
                stockEventProducer.publishStockLow(
                        new StockLowPayload(product.getId(), product.getSku(), product.getStockQuantity()));
            }
        }

        // Mark as processed (idempotency)
        processedOrderIdRepository.save(new ProcessedOrderId(orderId));

        stockEventProducer.publishStockReserved(new StockReservedPayload(orderId, reservedItems));
        log.info("Stock reserved for orderId={}", orderId);
    }
}
