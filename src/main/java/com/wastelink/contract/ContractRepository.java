package com.wastelink.contract;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractRepository extends JpaRepository<Contract, Long> {

    boolean existsByContractNo(String contractNo);

    @Query("""
            select c from Contract c
            where (c.sellerTenantId = :tenantId or c.buyerTenantId = :tenantId)
              and (:type is null or c.type = :type)
              and (:status is null or c.status = :status)
            """)
    Page<Contract> findForTenant(@Param("tenantId") Long tenantId, @Param("type") ContractType type,
                                 @Param("status") ContractStatus status, Pageable pageable);

    /** 只返回当前企业作为一方的合同；不是一方则视为不存在。 */
    @Query("select c from Contract c where c.id = :id and (c.sellerTenantId = :tenantId or c.buyerTenantId = :tenantId)")
    Optional<Contract> findForTenant(@Param("id") Long id, @Param("tenantId") Long tenantId);
}
