package com.wastelink.quality;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface QualityReportRepository extends JpaRepository<QualityReport, Long> {
    /** 确认、关联磅单前先锁行，两者按先后顺序执行 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM QualityReport r WHERE r.id = :id")
    Optional<QualityReport> findForUpdate(Long id);

    /** 本企业作为焚烧厂（买方）的合同下，某状态的检测报告 */
    @Query("""
            SELECT r FROM QualityReport r, Contract c
            WHERE c.id = r.contractId AND c.buyerTenantId = :buyerTenantId AND r.status = :status
            ORDER BY r.id
            """)
    List<QualityReport> findForBuyer(Long buyerTenantId, QualityReport.Status status);

    boolean existsByContractIdAndReportNo(Long contractId, String reportNo);

    List<QualityReport> findByContractIdOrderByReportedOnDescIdDesc(Long contractId);
}
