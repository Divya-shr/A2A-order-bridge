package com.divya.inventory;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PendingApprovalRepository extends JpaRepository<PendingApproval, Long> {
    List<PendingApproval> findByStatusOrderByCreatedAtDesc(String status);
    List<PendingApproval> findAllByOrderByCreatedAtDesc();
}
