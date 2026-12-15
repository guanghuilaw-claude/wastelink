package com.wastelink.access;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 当前账号的数据范围（需求 3.1）。负责人：本企业参与的全部合同；主管、操作员：分配给自己的合同。
 * 合同之外的地磅单、检测报告、结算单、统计都跟随合同范围。
 *
 * @param all         true 表示不按分配限制（负责人）
 * @param contractIds 分配给本账号的合同（all 为 true 时不用）
 */
public record AccessScope(Long tenantId, boolean all, Set<Long> contractIds) {
    public boolean allows(Long contractId) {
        return all || (contractId != null && contractIds.contains(contractId));
    }

    /** 给 SQL 的 IN 子句用：空集合换成一个不存在的 ID，避免空 IN */
    public Collection<Long> idsForQuery() {
        return contractIds.isEmpty() ? List.of(-1L) : contractIds;
    }
}
