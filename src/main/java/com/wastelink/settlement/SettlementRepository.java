package com.wastelink.settlement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {
    @Query("""
            SELECT s FROM Settlement s
            WHERE (s.sellerTenantId = :tid OR s.buyerTenantId = :tid)
              AND (:all = true OR s.contractId IN :ids)
              AND (:contractId IS NULL OR s.contractId = :contractId)
              AND (:status IS NULL OR s.status = :status)
            ORDER BY s.id DESC
            """)
    Page<Settlement> searchVisible(Long tid, boolean all, java.util.Collection<Long> ids, Long contractId, Settlement.Status status, Pageable pageable);
}
