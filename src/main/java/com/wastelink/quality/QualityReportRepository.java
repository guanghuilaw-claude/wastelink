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

    boolean existsByContractIdAndReportNo(Long contractId, String reportNo);

    List<QualityReport> findByContractIdOrderByReportedOnDescIdDesc(Long contractId);
}
