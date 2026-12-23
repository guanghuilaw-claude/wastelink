package com.wastelink.statement;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

public interface StatementRepository extends JpaRepository<Statement, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Statement s WHERE s.id = :id")
    Optional<Statement> findForUpdate(Long id);

    /** 当前账号能看到的对账单：本企业是合同一方，且合同在账号的数据范围内 */
    @Query("""
            SELECT s FROM Statement s
            WHERE (s.sellerTenantId = :tid OR s.buyerTenantId = :tid)
              AND (:all = true OR s.contractId IN :ids)
              AND (:contractId IS NULL OR s.contractId = :contractId)
              AND (:status IS NULL OR s.status = :status)
            ORDER BY s.id DESC
            """)
    Page<Statement> searchVisible(Long tid, boolean all, Collection<Long> ids, Long contractId, Statement.Status status,
                                  Pageable pageable);

    /** 同一合同中与给定期间重叠、仍有效（待确认或已确认）的对账单数 */
    @Query("""
            SELECT count(s) FROM Statement s
            WHERE s.contractId = :contractId
              AND s.status IN (com.wastelink.statement.Statement.Status.PENDING,
                               com.wastelink.statement.Statement.Status.CONFIRMED)
              AND s.periodStart <= :end AND s.periodEnd >= :start
            """)
    long countOverlapping(Long contractId, LocalDate start, LocalDate end);
}
