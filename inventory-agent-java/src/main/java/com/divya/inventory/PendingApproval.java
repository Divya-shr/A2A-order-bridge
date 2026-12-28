package com.divya.inventory;

import java.time.LocalDateTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "pending_approvals")
public class PendingApproval {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String contextId;

    @Column(nullable = false)
    private String requestedProduct;

    @Column(nullable = false)
    private int requestedQty;

    @Column(nullable = false)
    private String proposedProduct;

    @Column(nullable = false)
    private int proposedQty;

    @Column(nullable = false)
    private int proposedTotal;

    @Column(nullable = false)
    private int maxBudget;

    @Column(length = 500, nullable = false)
    private String reason;

    @Column(nullable = false)
    private String status;

    @Column(length = 500)
    private String resolutionNote;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime resolvedAt;

    public PendingApproval() {}

    public PendingApproval(String contextId, String requestedProduct, int requestedQty,
                           String proposedProduct, int proposedQty, int proposedTotal,
                           int maxBudget, String reason) {
        this.contextId = contextId;
        this.requestedProduct = requestedProduct;
        this.requestedQty = requestedQty;
        this.proposedProduct = proposedProduct;
        this.proposedQty = proposedQty;
        this.proposedTotal = proposedTotal;
        this.maxBudget = maxBudget;
        this.reason = reason;
        this.status = "PENDING";
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getContextId() { return contextId; }
    public String getRequestedProduct() { return requestedProduct; }
    public int getRequestedQty() { return requestedQty; }
    public String getProposedProduct() { return proposedProduct; }
    public int getProposedQty() { return proposedQty; }
    public int getProposedTotal() { return proposedTotal; }
    public int getMaxBudget() { return maxBudget; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public String getResolutionNote() { return resolutionNote; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }

    public void setStatus(String status) { this.status = status; }
    public void setResolutionNote(String resolutionNote) { this.resolutionNote = resolutionNote; }
    public void setResolvedAt(LocalDateTime resolvedAt) { this.resolvedAt = resolvedAt; }
}
