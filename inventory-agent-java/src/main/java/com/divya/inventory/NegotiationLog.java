package com.divya.inventory;

import java.time.LocalDateTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "negotiation_logs")
public class NegotiationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String contextId;

    @Column(nullable = false)
    private String requestedProduct;

    @Column(nullable = false)
    private int requestedQty;

    private String finalProduct;

    @Column(nullable = false)
    private int finalQty;

    @Column(nullable = false)
    private int maxBudget;

    @Column(nullable = false)
    private int totalCost;

    @Column(nullable = false)
    private String outcome;

    @Column(length = 600, nullable = false)
    private String summary;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public NegotiationLog() {}

    public NegotiationLog(String contextId, String requestedProduct, int requestedQty,
                          String finalProduct, int finalQty, int maxBudget,
                          int totalCost, String outcome, String summary) {
        this.contextId = contextId;
        this.requestedProduct = requestedProduct;
        this.requestedQty = requestedQty;
        this.finalProduct = finalProduct;
        this.finalQty = finalQty;
        this.maxBudget = maxBudget;
        this.totalCost = totalCost;
        this.outcome = outcome;
        this.summary = summary;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getContextId() { return contextId; }
    public String getRequestedProduct() { return requestedProduct; }
    public int getRequestedQty() { return requestedQty; }
    public String getFinalProduct() { return finalProduct; }
    public int getFinalQty() { return finalQty; }
    public int getMaxBudget() { return maxBudget; }
    public int getTotalCost() { return totalCost; }
    public String getOutcome() { return outcome; }
    public String getSummary() { return summary; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
