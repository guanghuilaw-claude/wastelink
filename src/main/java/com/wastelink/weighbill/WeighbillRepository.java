package com.wastelink.weighbill;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeighbillRepository extends JpaRepository<Weighbill, Long> {

    boolean existsByTenantIdAndBillNo(Long tenantId, String billNo);

    Optional<Weighbill> findByIdAndTenantId(Long id, Long tenantId);

    List<Weighbill> findByIdIn(Collection<Long> ids);

    List<Weighbill> findByInspectionReportId(Long reportId);

    /**
     * 当前企业可见的地磅单：录入的焚烧厂、供货合同的卖方、收购合同的双方。
     */
    @Query("""
            select w from Weighbill w
            where (w.tenantId = :me
                   or w.supplyContractId in (select c.id from Contract c where c.sellerTenantId = :me)
                   or w.purchaseContractId in (select c.id from Contract c
                                               where c.sellerTenantId = :me or c.buyerTenantId = :me))
              and (:contractId is null or w.supplyContractId = :contractId or w.purchaseContractId = :contractId)
              and (cast(:from as timestamp) is null or w.weighedAt >= :from)
              and (cast(:to as timestamp) is null or w.weighedAt < :to)
              and (:withoutReport = false or w.inspectionReportId is null)
            """)
    Page<Weighbill> findVisible(@Param("me") Long me, @Param("contractId") Long contractId,
                                @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to,
                                @Param("withoutReport") boolean withoutReport, Pageable pageable);

    /** 某合同在时间段内的地磅单（供货合同或收购合同）。 */
    @Query("""
            select w from Weighbill w
            where (w.supplyContractId = :contractId or w.purchaseContractId = :contractId)
              and w.weighedAt >= :from and w.weighedAt < :to
            order by w.weighedAt, w.id
            """)
    List<Weighbill> findForContractInPeriod(@Param("contractId") Long contractId, @Param("from") OffsetDateTime from,
                                            @Param("to") OffsetDateTime to);
}
