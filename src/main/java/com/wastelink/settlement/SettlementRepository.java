package com.wastelink.settlement;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    @Query("""
            select s from Settlement s
            where (s.sellerTenantId = :me or s.buyerTenantId = :me)
              and (:contractId is null or s.contractId = :contractId)
              and (:status is null or s.status = :status)
            """)
    Page<Settlement> findForTenant(@Param("me") Long me, @Param("contractId") Long contractId,
                                   @Param("status") SettlementStatus status, Pageable pageable);

    @Query("select s from Settlement s where s.id = :id and (s.sellerTenantId = :me or s.buyerTenantId = :me)")
    Optional<Settlement> findForTenant(@Param("id") Long id, @Param("me") Long me);
}
