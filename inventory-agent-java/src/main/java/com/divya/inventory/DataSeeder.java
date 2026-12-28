package com.divya.inventory;

import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DataSeeder {

    @Bean
    CommandLineRunner seedProducts(ProductRepository repository) {
        return args -> {
            if (repository.count() == 0) {
                repository.saveAll(List.of(
                    new Product("Wireless Keyboard", "keyboards", 2200, 2),
                    new Product("Wired Keyboard", "keyboards", 900, 10),
                    new Product("Gaming Mouse", "mice", 1499, 6),
                    new Product("USB-C Hub", "accessories", 1800, 4),
                    new Product("Laptop Stand", "accessories", 1200, 5)
                ));
            }
        };
    }
}
