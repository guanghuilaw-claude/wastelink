package com.wastelink.weighbridge;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WeighbridgeTicketRepository extends JpaRepository<WeighbridgeTicket, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM WeighbridgeTicket t WHERE t.id = :id")
    Optional<WeighbridgeTicket> findForUpdate(Long id);

    boolean existsByIncineratorTenantIdAndTicketNo(Long tenantId, String ticketNo);

    List<WeighbridgeTicket> findByIncineratorTenantIdAndTicketNoIn(Long tenantId, Collection<String> ticketNos);

    List<WeighbridgeTicket> findByQualityReportId(Long reportId);

    /**
     * 当前账号可见：本企业是供货合同或某一层收购合同的一方，且该合同在账号的数据范围内。列表、计数、合计共用。
     * 按合同筛选也只认本企业看得到的合同，不能拿别家的合同 ID 来试探。
     */
    String VISIBLE = """
            FROM weighbridge_ticket t
            WHERE EXISTS (SELECT 1 FROM ticket_contract tc JOIN contract c ON c.id = tc.contract_id
                          WHERE tc.ticket_id = t.id
                            AND (c.seller_tenant_id = :tid OR c.buyer_tenant_id = :tid)
                            AND (:all OR c.id IN (:ids))
                            AND (CAST(:contractId AS BIGINT) IS NULL OR c.id = :contractId))
              AND (CAST(:fromTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at >= :fromTs)
              AND (CAST(:toTs AS TIMESTAMPTZ) IS NULL OR t.weighed_at < :toTs)
              AND (CAST(:plate AS VARCHAR) IS NULL OR t.plate_no LIKE '%' || CAST(:plate AS VARCHAR) || '%')
              AND (CAST(:hasReport AS BOOLEAN) IS NULL OR (t.quality_report_id IS NOT NULL) = :hasReport)
            """;

    @Query(value = "SELECT t.* " + VISIBLE + " ORDER BY t.weighed_at DESC, t.id DESC",
            countQuery = "SELECT count(*) " + VISIBLE, nativeQuery = true)
    Page<WeighbridgeTicket> searchVisible(Long tid, boolean all, Collection<Long> ids, Long contractId, Instant fromTs, Instant toTs, String plate,
                                          Boolean hasReport, Pageable pageable);

    @Query(value = "SELECT COALESCE(SUM(t.net_weight), 0) " + VISIBLE, nativeQuery = true)
    BigDecimal sumVisible(Long tid, boolean all, Collection<Long> ids, Long contractId, Instant fromTs, Instant toTs, String plate,
                          Boolean hasReport);

    /** 某合同在结算期内的地磅单：供货合同，或买卖链上某一层的收购合同。 */
    @Query("""
            SELECT t FROM WeighbridgeTicket t
            WHERE (t.contractId = :contractId
                   OR t.id IN (SELECT l.ticketId FROM TicketLink l WHERE l.contractId = :contractId))
              AND t.weighedAt >= :fromTs AND t.weighedAt < :toTs
            ORDER BY t.weighedAt, t.id
            """)
    List<WeighbridgeTicket> findForSettlement(Long contractId, Instant fromTs, Instant toTs);
}
