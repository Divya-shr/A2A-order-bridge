package com.divya.inventory;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NegotiationLogRepository extends JpaRepository<NegotiationLog, Long> {
    List<NegotiationLog> findAllByOrderByCreatedAtDesc();
    List<NegotiationLog> findByRequestedProductIgnoreCaseOrderByCreatedAtDesc(String requestedProduct);
    List<NegotiationLog> findByContextIdOrderByCreatedAtAsc(String contextId);
}
