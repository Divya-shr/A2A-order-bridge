package com.divya.inventory;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workflow")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    public record ApprovalRequest(
        String contextId,
        String requestedProduct,
        int requestedQty,
        String proposedProduct,
        int proposedQty,
        int proposedTotal,
        int maxBudget,
        String reason
    ) {}

    public record LogRequest(
        String contextId,
        String requestedProduct,
        int requestedQty,
        String finalProduct,
        int finalQty,
        int maxBudget,
        int totalCost,
        String outcome,
        String summary
    ) {}

    @PostMapping("/approvals")
    public ResponseEntity<?> createApproval(@RequestBody ApprovalRequest req) {
        try {
            PendingApproval saved = workflowService.createPendingApproval(
                req.contextId(), req.requestedProduct(), req.requestedQty(),
                req.proposedProduct(), req.proposedQty(), req.proposedTotal(),
                req.maxBudget(), req.reason()
            );
            return ResponseEntity.status(HttpStatus.CREATED).body(saved);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    @GetMapping("/approvals")
    public List<PendingApproval> listApprovals(@RequestParam(required = false) String status) {
        return workflowService.getApprovals(status);
    }

    @PostMapping("/approvals/{id}/resolve")
    public ResponseEntity<?> resolveApproval(
        @PathVariable Long id,
        @RequestParam boolean approve,
        @RequestParam(required = false) String note
    ) {
        try {
            return ResponseEntity.ok(workflowService.resolveApproval(id, approve, note));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ex.getMessage());
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
        }
    }

    @PostMapping("/memory")
    public ResponseEntity<NegotiationLog> recordMemory(@RequestBody LogRequest req) {
        NegotiationLog saved = workflowService.recordLog(
            req.contextId(), req.requestedProduct(), req.requestedQty(),
            req.finalProduct(), req.finalQty(), req.maxBudget(),
            req.totalCost(), req.outcome(), req.summary()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/memory")
    public List<NegotiationLog> getMemory(
        @RequestParam(required = false) String product,
        @RequestParam(required = false) String contextId
    ) {
        return workflowService.getLogs(product, contextId);
    }
}
