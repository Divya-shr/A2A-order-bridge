package com.divya.inventory;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowService {

    private final PendingApprovalRepository approvalRepository;
    private final NegotiationLogRepository logRepository;
    private final InventoryService inventoryService;

    public WorkflowService(PendingApprovalRepository approvalRepository,
                           NegotiationLogRepository logRepository,
                           InventoryService inventoryService) {
        this.approvalRepository = approvalRepository;
        this.logRepository = logRepository;
        this.inventoryService = inventoryService;
    }

    @Transactional
    public PendingApproval createPendingApproval(String contextId, String requestedProduct, int requestedQty,
                                                 String proposedProduct, int proposedQty, int proposedTotal,
                                                 int maxBudget, String reason) {
        if (requestedQty <= 0 || proposedQty <= 0) {
            throw new IllegalArgumentException("Requested and proposed quantities must be positive.");
        }
        PendingApproval saved = approvalRepository.save(new PendingApproval(
            contextId, requestedProduct, requestedQty,
            proposedProduct, proposedQty, proposedTotal,
            maxBudget, reason
        ));
        recordLog(
            contextId, requestedProduct, requestedQty,
            proposedProduct, 0, maxBudget, 0,
            "PENDING_APPROVAL",
            "Paused for human approval (#" + saved.getId() + "): " + reason
        );
        return saved;
    }

    public List<PendingApproval> getApprovals(String status) {
        if (status == null || status.isBlank()) {
            return approvalRepository.findAllByOrderByCreatedAtDesc();
        }
        return approvalRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase());
    }

    @Transactional
    public PendingApproval resolveApproval(Long id, boolean approve, String note) {
        PendingApproval approval = approvalRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Approval not found: " + id));

        if (!"PENDING".equals(approval.getStatus())) {
            throw new IllegalStateException("Approval " + id + " is already " + approval.getStatus());
        }

        approval.setResolvedAt(LocalDateTime.now());

        if (approve) {
            String result = inventoryService.reserveItem(
                approval.getProposedProduct(), approval.getProposedQty()
            );
            if (result.startsWith("Reserved ")) {
                approval.setStatus("APPROVED");
                String suffix = (note == null || note.isBlank()) ? "" : " | Note: " + note;
                approval.setResolutionNote(result + suffix);
                recordLog(
                    approval.getContextId(), approval.getRequestedProduct(), approval.getRequestedQty(),
                    approval.getProposedProduct(), approval.getProposedQty(), approval.getMaxBudget(),
                    approval.getProposedTotal(), "APPROVED_AND_RESERVED", result
                );
            } else {
                approval.setStatus("FAILED");
                approval.setResolutionNote(result);
                recordLog(
                    approval.getContextId(), approval.getRequestedProduct(), approval.getRequestedQty(),
                    approval.getProposedProduct(), 0, approval.getMaxBudget(),
                    0, "RESERVATION_FAILED", result
                );
            }
        } else {
            String rejectReason = (note == null || note.isBlank())
                ? "Rejected by human reviewer."
                : note;
            approval.setStatus("REJECTED");
            approval.setResolutionNote(rejectReason);
            recordLog(
                approval.getContextId(), approval.getRequestedProduct(), approval.getRequestedQty(),
                approval.getProposedProduct(), 0, approval.getMaxBudget(),
                0, "REJECTED_BY_HUMAN",
                "Rejected substitute " + approval.getProposedProduct() + ". Reason: " + rejectReason
            );
        }

        return approvalRepository.save(approval);
    }

    public NegotiationLog recordLog(String contextId, String requestedProduct, int requestedQty,
                                    String finalProduct, int finalQty, int maxBudget,
                                    int totalCost, String outcome, String summary) {
        return logRepository.save(new NegotiationLog(
            contextId, requestedProduct, requestedQty,
            finalProduct, finalQty, maxBudget,
            totalCost, outcome, summary
        ));
    }

    public List<NegotiationLog> getLogs(String requestedProduct, String contextId) {
        if (contextId != null && !contextId.isBlank()) {
            return logRepository.findByContextIdOrderByCreatedAtAsc(contextId);
        }
        if (requestedProduct != null && !requestedProduct.isBlank()) {
            return logRepository.findByRequestedProductIgnoreCaseOrderByCreatedAtDesc(requestedProduct);
        }
        return logRepository.findAllByOrderByCreatedAtDesc();
    }
}
