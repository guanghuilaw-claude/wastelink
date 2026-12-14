package com.wastelink.quality;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QualityReportRepository extends JpaRepository<QualityReport, Long> {
    boolean existsByContractIdAndReportNo(Long contractId, String reportNo);

    List<QualityReport> findByContractIdOrderByReportedOnDescIdDesc(Long contractId);
}
