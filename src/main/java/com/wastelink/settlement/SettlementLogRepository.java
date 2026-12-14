package com.wastelink.settlement;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementLogRepository extends JpaRepository<SettlementLog, Long> {

    List<SettlementLog> findBySettlementIdOrderById(Long settlementId);
}
