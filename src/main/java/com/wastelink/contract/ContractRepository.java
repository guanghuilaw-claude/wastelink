package com.wastelink.contract;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ContractRepository extends JpaRepository<Contract, Long> {

    @Query("""
            SELECT c FROM Contract c
            WHERE (c.sellerTenantId = :tid OR c.buyerTenantId = :tid)
              AND (:all = true OR c.id IN :ids)
              AND (:status IS NULL OR c.status = :status)
              AND (:type IS NULL OR c.type = :type)
              AND (:kw IS NULL OR c.name LIKE CONCAT('%', CAST(:kw AS string), '%')
                   OR c.contractNo LIKE CONCAT('%', CAST(:kw AS string), '%'))
            ORDER BY c.id DESC
            """)
    Page<Contract> searchVisible(Long tid, boolean all, java.util.Collection<Long> ids, Contract.Status status, Contract.Type type, String kw, Pageable pageable);
}
