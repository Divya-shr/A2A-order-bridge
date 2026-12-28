package com.divya.inventory;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final ProductRepository repository;

    public InventoryService(ProductRepository repository) {
        this.repository = repository;
    }

    public List<Product> getAllProducts() {
        return repository.findAll();
    }

    public String checkStock(String productName) {
        Optional<Product> match = repository.findByNameIgnoreCase(productName);
        if (match.isEmpty()) {
            return "Product not found: " + productName;
        }
        Product p = match.get();
        return p.getName() + " | price: INR " + p.getPrice() + " | stock: " + p.getStockQty();
    }

    @Transactional
    public String reserveItem(String productName, int quantity) {
        if (quantity <= 0) {
            return "Quantity must be positive.";
        }
        Optional<Product> match = repository.findByNameIgnoreCase(productName);
        if (match.isEmpty()) {
            return "Product not found: " + productName;
        }
        Product p = match.get();
        if (p.getStockQty() < quantity) {
            List<Product> alternatives = repository.findByCategoryIgnoreCase(p.getCategory());
            return "Insufficient stock for " + p.getName() + " (available: " + p.getStockQty()
                + ", price: INR " + p.getPrice() + "). Category options: " + formatOptions(alternatives);
        }
        p.setStockQty(p.getStockQty() - quantity);
        repository.save(p);
        int total = p.getPrice() * quantity;
        return "Reserved " + quantity + " x " + p.getName()
            + " | total: INR " + total + " | remaining stock: " + p.getStockQty();
    }

    private String formatOptions(List<Product> items) {
        return items.stream()
            .map(i -> i.getName() + " (INR " + i.getPrice() + ", stock " + i.getStockQty() + ")")
            .reduce((a, b) -> a + ", " + b)
            .orElse("none");
    }
}
