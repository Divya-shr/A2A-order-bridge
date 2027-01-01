package com.divya.inventory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class A2aTaskService {

    private static final Pattern BUDGET_PATTERN = Pattern.compile(
        "(?:under|budget|max(?:\\s+budget)?|cap)\\s*(?:inr|rs\\.?|₹)?\\s*(\\d+(?:,\\d+)*)"
    );
    private static final Pattern QTY_PATTERN = Pattern.compile("\\b(\\d+)\\b");

    private final InventoryService inventoryService;
    private final ProductRepository productRepository;
    private final Map<String, Map<String, Object>> taskStore = new ConcurrentHashMap<>();

    public A2aTaskService(InventoryService inventoryService, ProductRepository productRepository) {
        this.inventoryService = inventoryService;
        this.productRepository = productRepository;
    }

    public Map<String, Object> handleSendMessage(Map<String, Object> params) {
        if (params == null || !(params.get("message") instanceof Map<?, ?> rawMessage)) {
            throw new IllegalArgumentException("Missing 'params.message' object.");
        }

        String contextId = extractString(rawMessage.get("contextId"));
        if (contextId == null || contextId.isBlank()) {
            contextId = "ctx-" + UUID.randomUUID().toString().substring(0, 8);
        }

        String text = extractText(rawMessage);
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Message must contain a non-empty text part.");
        }

        String lower = text.toLowerCase(Locale.ROOT);
        List<Product> products = productRepository.findAll();

        String state = "TASK_STATE_COMPLETED";
        String reply;
        Map<String, Object> metadata = new LinkedHashMap<>();

        boolean wantsReserve = lower.contains("reserve") || lower.contains("order")
            || lower.contains("buy") || lower.contains("book");
        boolean wantsList = lower.contains("list") || lower.contains("catalog")
            || lower.contains("all products") || lower.contains("show products");

        if (wantsReserve) {
            Product matched = findProductInText(lower, products);
            if (matched == null) {
                state = "TASK_STATE_INPUT_REQUIRED";
                reply = "Product not recognized. Available items: " + formatCatalog(products);
                metadata.put("action", "PRODUCT_NOT_FOUND");
                metadata.put("catalog", toProductMaps(products));
            } else {
                Integer maxBudget = parseBudget(lower);
                int qty = parseQuantity(stripBudgetPhrase(lower));
                int total = matched.getPrice() * qty;
                List<Product> alternatives = productRepository.findByCategoryIgnoreCase(matched.getCategory());

                if (qty <= 0) {
                    state = "TASK_STATE_INPUT_REQUIRED";
                    reply = "Quantity must be positive.";
                    metadata.put("action", "INVALID_QUANTITY");
                } else if (matched.getStockQty() < qty) {
                    state = "TASK_STATE_INPUT_REQUIRED";
                    String baseMsg = inventoryService.reserveItem(matched.getName(), qty);
                    String budgetNote = (maxBudget != null && matched.getStockQty() * matched.getPrice() > maxBudget)
                        ? ". Even available stock (" + matched.getStockQty() + " units) costs INR "
                            + (matched.getStockQty() * matched.getPrice()) + ", exceeding budget INR " + maxBudget + "."
                        : "";
                    reply = baseMsg + budgetNote;
                    metadata.put("action", "INSUFFICIENT_STOCK");
                    metadata.put("requestedProduct", matched.getName());
                    metadata.put("requestedQty", qty);
                    metadata.put("availableStock", matched.getStockQty());
                    metadata.put("unitPrice", matched.getPrice());
                    if (maxBudget != null) {
                        metadata.put("maxBudget", maxBudget);
                    }
                    metadata.put("alternatives", toProductMaps(alternatives));
                } else if (maxBudget != null && total > maxBudget) {
                    state = "TASK_STATE_INPUT_REQUIRED";
                    reply = qty + " x " + matched.getName() + " costs INR " + total
                        + ", exceeding budget INR " + maxBudget + ". Category options: " + formatCatalog(alternatives);
                    metadata.put("action", "OVER_BUDGET");
                    metadata.put("requestedProduct", matched.getName());
                    metadata.put("requestedQty", qty);
                    metadata.put("totalCost", total);
                    metadata.put("maxBudget", maxBudget);
                    metadata.put("alternatives", toProductMaps(alternatives));
                } else {
                    int remainingStock = matched.getStockQty() - qty;
                    String reservationResult = inventoryService.reserveItem(matched.getName(), qty);
                    reply = reservationResult;
                    metadata.put("action", "RESERVED");
                    metadata.put("product", matched.getName());
                    metadata.put("quantity", qty);
                    metadata.put("totalCost", total);
                    metadata.put("remainingStock", remainingStock);
                    if (maxBudget != null) {
                        metadata.put("maxBudget", maxBudget);
                        metadata.put("budgetRemaining", maxBudget - total);
                    }
                }
            }
        } else if (wantsList) {
            reply = "Inventory catalog: " + formatCatalog(products);
            metadata.put("action", "LIST_CATALOG");
            metadata.put("catalog", toProductMaps(products));
        } else {
            Product matched = findProductInText(lower, products);
            if (matched != null) {
                reply = inventoryService.checkStock(matched.getName());
                metadata.put("action", "CHECK_STOCK");
                metadata.put("product", toProductMap(matched));
            } else {
                reply = "Try asking to list products, check stock for an item, or reserve quantity "
                    + "(e.g., 'Reserve 3 Wireless Keyboards under INR 4000'). Available items: "
                    + formatCatalog(products);
                metadata.put("action", "HELP");
                metadata.put("catalog", toProductMaps(products));
            }
        }

        Map<String, Object> task = buildTask(contextId, state, reply, metadata);
        taskStore.put((String) task.get("id"), task);
        return task;
    }

    public Map<String, Object> getTask(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            return null;
        }
        return taskStore.get(taskId);
    }

    private Map<String, Object> buildTask(String contextId, String state, String text,
                                          Map<String, Object> metadata) {
        String taskId = "task-" + UUID.randomUUID().toString().substring(0, 8);
        String artifactId = "art-" + UUID.randomUUID().toString().substring(0, 8);

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("state", state);
        status.put("timestamp", Instant.now().toString());

        Map<String, Object> part = new LinkedHashMap<>();
        part.put("text", text);

        Map<String, Object> artifact = new LinkedHashMap<>();
        artifact.put("artifactId", artifactId);
        artifact.put("name", "inventory-result");
        artifact.put("parts", List.of(part));

        Map<String, Object> task = new LinkedHashMap<>();
        task.put("id", taskId);
        task.put("contextId", contextId);
        task.put("status", status);
        task.put("artifacts", List.of(artifact));
        task.put("metadata", metadata);
        return task;
    }

    private String extractText(Map<?, ?> message) {
        Object rawParts = message.get("parts");
        if (!(rawParts instanceof List<?> parts)) {
            return null;
        }
        for (Object item : parts) {
            if (item instanceof Map<?, ?> part) {
                String text = extractString(part.get("text"));
                if (text != null && !text.isBlank()) {
                    return text.trim();
                }
            }
        }
        return null;
    }

    private String extractString(Object value) {
        return value instanceof String s ? s : null;
    }

    private Product findProductInText(String lowerText, List<Product> products) {
        List<Product> sorted = new ArrayList<>(products);
        sorted.sort(Comparator.comparingInt((Product p) -> p.getName().length()).reversed());
        for (Product product : sorted) {
            if (lowerText.contains(product.getName().toLowerCase(Locale.ROOT))) {
                return product;
            }
        }
        return null;
    }

    private Integer parseBudget(String lowerText) {
        Matcher matcher = BUDGET_PATTERN.matcher(lowerText);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1).replace(",", ""));
        }
        return null;
    }

    private String stripBudgetPhrase(String lowerText) {
        return BUDGET_PATTERN.matcher(lowerText).replaceAll(" ");
    }

    private int parseQuantity(String textWithoutBudget) {
        Matcher matcher = QTY_PATTERN.matcher(textWithoutBudget);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return 1;
    }

    private String formatCatalog(List<Product> products) {
        return products.stream()
            .map(p -> p.getName() + " (INR " + p.getPrice() + ", stock " + p.getStockQty() + ")")
            .reduce((a, b) -> a + ", " + b)
            .orElse("none");
    }

    private List<?> toProductMaps(List<Product> products) {
        return products.stream().map(this::toProductMap).toList();
    }

    private Map<String, Object> toProductMap(Product p) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", p.getId());
        map.put("name", p.getName());
        map.put("category", p.getCategory());
        map.put("price", p.getPrice());
        map.put("stockQty", p.getStockQty());
        return map;
    }
}
