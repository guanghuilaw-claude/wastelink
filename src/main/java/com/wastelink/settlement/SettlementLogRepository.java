package com.wastelink.settlement;

import org.springframework.data.repository.Repository;

import java.util.List;

/** 只提供新增和查询，不提供修改、删除。 */
public interface SettlementLogRepository extends Repository<SettlementLog, Long> {
    SettlementLog save(SettlementLog log);

    List<SettlementLog> findBySettlementIdOrderByIdAsc(Long settlementId);
}
