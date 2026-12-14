package com.wastelink.settlement;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SettlementLineRepository extends JpaRepository<SettlementLine, Long> {

    /** 地磅单是否在任一有效结算单里（任何合同、任何状态）。 */
    boolean existsByWeighbillIdAndActiveTrue(Long weighbillId);

    /**
     * 地磅单是否被锁定：所在结算单已提交、已确认或在申请修改中。
     * 只在草稿结算单里的地磅单仍可修正，提交结算单时会按最新数据重新计价。
     */
    @Query("""
            select count(l) > 0 from SettlementLine l
            where l.weighbillId in :ids and l.active
              and l.settlement.status <> com.wastelink.settlement.SettlementStatus.DRAFT
            """)
    boolean anyLocked(@Param("ids") Collection<Long> weighbillIds);

    List<SettlementLine> findByContractIdAndWeighbillIdInAndActiveTrue(Long contractId, Collection<Long> weighbillIds);

    List<SettlementLine> findByWeighbillIdInAndActiveTrue(Collection<Long> weighbillIds);
}
