package com.wastelink.settlement;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementLineRepository extends JpaRepository<SettlementLine, Long> {

    /** 地磅单是否已进入任一有效结算单（任何合同）。 */
    boolean existsByWeighbillIdAndActiveTrue(Long weighbillId);

    boolean existsByWeighbillIdInAndActiveTrue(Collection<Long> weighbillIds);

    List<SettlementLine> findByContractIdAndWeighbillIdInAndActiveTrue(Long contractId, Collection<Long> weighbillIds);

    List<SettlementLine> findByWeighbillIdInAndActiveTrue(Collection<Long> weighbillIds);
}
