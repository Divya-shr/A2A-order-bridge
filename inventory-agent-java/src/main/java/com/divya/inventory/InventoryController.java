package com.divya.inventory;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class InventoryController {

    private final InventoryService service;

    public InventoryController(InventoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<Product> all() {
        return service.getAllProducts();
    }

    @GetMapping("/check")
    public String check(@RequestParam String name) {
        return service.checkStock(name);
    }

    @PostMapping("/reserve")
    public String reserve(@RequestParam String name, @RequestParam int qty) {
        return service.reserveItem(name, qty);
    }
}
