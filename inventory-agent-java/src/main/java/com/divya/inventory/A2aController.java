package com.divya.inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class A2aController {

    private final A2aTaskService taskService;

    public A2aController(A2aTaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping("/.well-known/agent-card.json")
    public Map<String, Object> getAgentCard() {
        Map<String, Object> interfaceInfo = new LinkedHashMap<>();
        interfaceInfo.put("url", "http://localhost:8080");
        interfaceInfo.put("protocolBinding", "JSONRPC");
        interfaceInfo.put("protocolVersion", "1.0");

        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("streaming", false);
        capabilities.put("pushNotifications", false);
        capabilities.put("extendedAgentCard", false);

        Map<String, Object> checkStockSkill = new LinkedHashMap<>();
        checkStockSkill.put("id", "check-stock");
        checkStockSkill.put("name", "Check Stock");
        checkStockSkill.put("description", "Looks up current price and available stock quantity for a product.");
        checkStockSkill.put("tags", List.of("inventory", "stock", "pricing"));

        Map<String, Object> reserveSkill = new LinkedHashMap<>();
        reserveSkill.put("id", "reserve-order");
        reserveSkill.put("name", "Reserve Order");
        reserveSkill.put("description", "Reserves requested quantity atomically or returns in-category alternatives.");
        reserveSkill.put("tags", List.of("orders", "reservation", "negotiation"));

        Map<String, Object> catalogSkill = new LinkedHashMap<>();
        catalogSkill.put("id", "list-catalog");
        catalogSkill.put("name", "List Catalog");
        catalogSkill.put("description", "Lists all available inventory products with prices and stock levels.");
        catalogSkill.put("tags", List.of("catalog", "inventory"));

        Map<String, Object> card = new LinkedHashMap<>();
        card.put("name", "Inventory Order Agent");
        card.put("description", "Checks real-time warehouse stock, proposes alternatives, and reserves items inside H2/PostgreSQL.");
        card.put("version", "1.0.0");
        card.put("supportedInterfaces", List.of(interfaceInfo));
        card.put("capabilities", capabilities);
        card.put("defaultInputModes", List.of("text/plain"));
        card.put("defaultOutputModes", List.of("text/plain"));
        card.put("skills", List.of(checkStockSkill, reserveSkill, catalogSkill));
        return card;
    }

    @PostMapping("/")
    @SuppressWarnings("unchecked")
            public ResponseEntity<?> handleJsonRpc(@RequestBody Map<String, Object> request) {
        Object id = request.get("id");
        Object rawMethod = request.get("method");
        if (!(rawMethod instanceof String method) || method.isBlank()) {
            return ResponseEntity.ok()
                .header("A2A-Version", "1.0")
                .body(jsonRpcError(id, -32600, "Invalid Request: missing 'method'."));
        }

        Map<String, Object> params = request.get("params") instanceof Map<?, ?> p
            ? (Map<String, Object>) p
            : Map.of();

        try {
            if ("SendMessage".equals(method)) {
                Map<String, Object> task = taskService.handleSendMessage(params);
                return ResponseEntity.ok()
                    .header("A2A-Version", "1.0")
                    .body(jsonRpcResult(id, Map.of("task", task)));
            }
            if ("GetTask".equals(method)) {
                Object taskId = params.get("id");
                Map<String, Object> task = taskId instanceof String s ? taskService.getTask(s) : null;
                if (task == null) {
                    return ResponseEntity.ok()
                        .header("A2A-Version", "1.0")
                        .body(jsonRpcError(id, -32001, "Task not found."));
                }
                return ResponseEntity.ok()
                    .header("A2A-Version", "1.0")
                    .body(jsonRpcResult(id, Map.of("task", task)));
            }
            return ResponseEntity.ok()
                .header("A2A-Version", "1.0")
                .body(jsonRpcError(id, -32601, "Method not found: " + method));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.ok()
                .header("A2A-Version", "1.0")
                .body(jsonRpcError(id, -32602, ex.getMessage()));
        }
    }

    private Map<String, Object> jsonRpcResult(Object id, Map<String, Object> result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("result", result);
        return response;
    }

    private Map<String, Object> jsonRpcError(Object id, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", error);
        return response;
    }
}
