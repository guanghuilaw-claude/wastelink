package com.wastelink.inspection;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InspectionReportRepository extends JpaRepository<InspectionReport, Long> {

    boolean existsByContractIdAndReportNo(Long contractId, String reportNo);

    /**
     * 可见的检测报告：供货合同双方，以及报告所关联地磅单的收购合同双方（供应端据此看到热值和含水率）。
     */
    String VISIBLE = """
            (r.contractId in (select c.id from Contract c where c.sellerTenantId = :me or c.buyerTenantId = :me)
             or exists (select 1 from Weighbill w, Contract pc
                        where w.inspectionReportId = r.id and pc.id = w.purchaseContractId
                          and (pc.sellerTenantId = :me or pc.buyerTenantId = :me)))
            """;

    @Query("select r from InspectionReport r where " + VISIBLE
            + " and (:contractId is null or r.contractId = :contractId)"
            + " and (:status is null or r.status = :status)")
    Page<InspectionReport> findVisible(@Param("me") Long me, @Param("contractId") Long contractId,
                                       @Param("status") ReportStatus status, Pageable pageable);

    @Query("select r from InspectionReport r where r.id = :id and " + VISIBLE)
    Optional<InspectionReport> findVisible(@Param("id") Long id, @Param("me") Long me);
}
