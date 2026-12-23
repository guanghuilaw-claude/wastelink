package com.wastelink.contract;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ContractRepository extends JpaRepository<Contract, Long> {

    /** 锁住合同行再读：修改、确认、终止、生成对账单按先后顺序执行 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contract c WHERE c.id = :id")
    Optional<Contract> findForUpdate(Long id);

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
