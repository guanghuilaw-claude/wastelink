package com.wastelink.settlement;

import com.wastelink.access.ContractAccess;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 查“已按未抽检结算”的车次。结算单金额在生成时固定，之后补挂检测报告不会改它，页面据此提示。
 * 只返回本企业是一方、且当前账号有权看的结算单：收购合同的结算情况不能让焚烧厂看到。
 */
@Component
public class UnsampledSettlements {
    private final NamedParameterJdbcTemplate jdbc;
    private final ContractAccess access;

    public UnsampledSettlements(NamedParameterJdbcTemplate jdbc, ContractAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    /** 磅单 id → 按未抽检计价的结算单号 */
    public Map<Long, List<String>> byTicket(Collection<Long> ticketIds) {
        Map<Long, List<String>> result = new HashMap<>();
        if (ticketIds.isEmpty()) {
            return result;
        }
        var scope = access.scope();
        jdbc.query("""
                SELECT si.ticket_id, si.contract_id, s.settlement_no
                FROM settlement_item si JOIN settlement s ON s.id = si.settlement_id
                WHERE si.active AND si.calorific_value IS NULL AND si.ticket_id IN (:ids)
                  AND (s.seller_tenant_id = :tid OR s.buyer_tenant_id = :tid)
                ORDER BY s.id
                """, new MapSqlParameterSource("ids", ticketIds).addValue("tid", scope.tenantId()), rs -> {
            if (scope.allows(rs.getLong("contract_id"))) {
                result.computeIfAbsent(rs.getLong("ticket_id"), k -> new ArrayList<>())
                        .add(rs.getString("settlement_no"));
            }
        });
        return result;
    }
}
