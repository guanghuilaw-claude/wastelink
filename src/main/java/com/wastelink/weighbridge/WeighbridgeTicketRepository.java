package com.wastelink.weighbridge;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface WeighbridgeTicketRepository extends JpaRepository<WeighbridgeTicket, Long> {
    boolean existsByIncineratorTenantIdAndTicketNo(Long tenantId, String ticketNo);

    List<WeighbridgeTicket> findByIncineratorTenantIdAndTicketNoIn(Long tenantId, Collection<String> ticketNos);

    List<WeighbridgeTicket> findByQualityReportId(Long reportId);

    /** 当前账号可见：本企业是供货合同或收购合同的一方，且该合同在账号的数据范围内。 */
    @Query(value = """
            SELECT t.* FROM weighbridge_ticket t
            JOIN contract c ON c.id = t.contract_id
            LEFT JOIN contract sc ON sc.id = t.source_contract_id
            WHERE (((c.seller_tenant_id = :tid OR c.buyer_tenant_id = :tid) AND (:all OR c.id IN (:ids)))
                   OR ((sc.seller_tenant_id = :tid OR sc.buyer_tenant_id = :tid) AND (:all OR sc.id IN (:ids))))
              AND (CAST(:contractId AS BIGINT) IS NULL OR t.contract_id = :contractId OR t.source_contract_id = :contractId)
              AND (CAST(:fromTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at >= :fromTs)
              AND (CAST(:toTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at < :toTs)
              AND (CAST(:plate AS VARCHAR) IS NULL OR t.plate_no LIKE '%' || CAST(:plate AS VARCHAR) || '%')
              AND (CAST(:hasReport AS BOOLEAN) IS NULL OR (t.quality_report_id IS NOT NULL) = :hasReport)
            ORDER BY t.weighed_at DESC, t.id DESC
            """, countQuery = """
            SELECT count(*) FROM weighbridge_ticket t
            JOIN contract c ON c.id = t.contract_id
            LEFT JOIN contract sc ON sc.id = t.source_contract_id
            WHERE (((c.seller_tenant_id = :tid OR c.buyer_tenant_id = :tid) AND (:all OR c.id IN (:ids)))
                   OR ((sc.seller_tenant_id = :tid OR sc.buyer_tenant_id = :tid) AND (:all OR sc.id IN (:ids))))
              AND (CAST(:contractId AS BIGINT) IS NULL OR t.contract_id = :contractId OR t.source_contract_id = :contractId)
              AND (CAST(:fromTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at >= :fromTs)
              AND (CAST(:toTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at < :toTs)
              AND (CAST(:plate AS VARCHAR) IS NULL OR t.plate_no LIKE '%' || CAST(:plate AS VARCHAR) || '%')
              AND (CAST(:hasReport AS BOOLEAN) IS NULL OR (t.quality_report_id IS NOT NULL) = :hasReport)
            """, nativeQuery = true)
    Page<WeighbridgeTicket> searchVisible(Long tid, boolean all, Collection<Long> ids, Long contractId, Instant fromTs, Instant toTs, String plate,
                                          Boolean hasReport, Pageable pageable);

    /** 某合同在结算期内的地磅单（供货合同按 contract_id，收购合同按 source_contract_id）。 */
    @Query("""
            SELECT t FROM WeighbridgeTicket t
            WHERE (t.contractId = :contractId OR t.sourceContractId = :contractId)
              AND t.weighedAt >= :fromTs AND t.weighedAt < :toTs
            ORDER BY t.weighedAt, t.id
            """)
    List<WeighbridgeTicket> findForSettlement(Long contractId, Instant fromTs, Instant toTs);
}
