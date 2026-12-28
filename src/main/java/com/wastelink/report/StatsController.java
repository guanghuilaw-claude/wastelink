package com.wastelink.report;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.security.SecurityUtils;
import com.wastelink.weighbridge.TicketService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

/**
 * 统计报表：按对方企业、月份、热值档位统计吨数和金额。
 * 数据口径：未作废结算单的明细（含待确认），direction 区分本企业是卖方（应收）还是买方（应付）。
 */
@RestController
@RequestMapping("/api/stats")
public class StatsController {
    private final JdbcTemplate jdbc;

    private final ContractAccess access;

    public StatsController(JdbcTemplate jdbc,
            ContractAccess access) {
        this.access = access;
        this.jdbc = jdbc;
    }

    public enum GroupBy { COUNTERPARTY, MONTH, TIER }

    public record Row(String key, String direction, long ticketCount, BigDecimal netWeight, BigDecimal settledWeight,
                      BigDecimal amount) {
    }

    public record Overview(long ticketCount, BigDecimal netWeight, long unsettledTicketCount,
                           BigDecimal receivable, BigDecimal payable, long pendingSettlements) {
    }

    /** 概览：期间内过磅量、未结算量、应收应付金额 */
    @GetMapping("/overview")
    public ApiResponse<Overview> overview(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Long tid = SecurityUtils.tenantId();
        String scope = scopeSql("c.id");
        Timestamp f = ts(from);
        Timestamp t = ts(to.plusDays(1));
        // 供应链企业同时是供货、收购两份合同的一方，同一张磅单会连出两行，先按磅单归并再汇总
        var tickets = jdbc.queryForMap("""
                SELECT count(*) AS n, coalesce(sum(x.net_weight), 0) AS w,
                       count(*) FILTER (WHERE x.unsettled) AS u
                FROM (
                    SELECT t.id, t.net_weight,
                           bool_or(NOT EXISTS (SELECT 1 FROM settlement_item si
                               WHERE si.ticket_id = t.id AND si.contract_id = c.id AND si.active)) AS unsettled
                    FROM weighbridge_ticket t
                    JOIN ticket_contract tc ON tc.ticket_id = t.id
                    JOIN contract c ON c.id = tc.contract_id
                    WHERE (c.seller_tenant_id = ? OR c.buyer_tenant_id = ?)
                      AND t.weighed_at >= ? AND t.weighed_at < ?
                """ + scope + """
                     GROUP BY t.id, t.net_weight
                ) x
                """, tid, tid, f, t);
        var money = jdbc.queryForMap("""
                SELECT coalesce(sum(total_amount) FILTER (WHERE seller_tenant_id = ?), 0) AS recv,
                       coalesce(sum(total_amount) FILTER (WHERE buyer_tenant_id = ?), 0) AS pay,
                       count(*) FILTER (WHERE status = 'PENDING') AS pending
                FROM settlement
                WHERE (seller_tenant_id = ? OR buyer_tenant_id = ?) AND status <> 'CANCELLED'
                  AND period_start <= ? AND period_end >= ?
                """ + scopeSql("contract_id"), tid, tid, tid, tid, to, from);
        return ApiResponse.ok(new Overview(((Number) tickets.get("n")).longValue(), (BigDecimal) tickets.get("w"),
                ((Number) tickets.get("u")).longValue(), (BigDecimal) money.get("recv"), (BigDecimal) money.get("pay"),
                ((Number) money.get("pending")).longValue()));
    }

    /** 分组统计。日期为过磅日期（北京时间），含起止两天。 */
    @GetMapping("/settlement")
    public ApiResponse<List<Row>> settlement(
            @RequestParam GroupBy groupBy,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            throw BizException.badRequest("截止日期不能早于开始日期");
        }
        Long tid = SecurityUtils.tenantId();
        String key = switch (groupBy) {
            case COUNTERPARTY -> "ct.name";
            case MONTH -> "to_char(t.weighed_at AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM')";
            case TIER -> "si.tier_label";
        };
        String sql = """
                SELECT %s AS k,
                       CASE WHEN s.seller_tenant_id = ? THEN '应收' ELSE '应付' END AS dir,
                       count(*) AS n, sum(si.net_weight) AS w,
                       coalesce(sum(si.net_weight) FILTER (WHERE si.result = 'PRICED'), 0) AS sw,
                       sum(si.amount) AS a
                FROM settlement_item si
                JOIN settlement s ON s.id = si.settlement_id
                JOIN weighbridge_ticket t ON t.id = si.ticket_id
                JOIN tenant ct ON ct.id = CASE WHEN s.seller_tenant_id = ? THEN s.buyer_tenant_id ELSE s.seller_tenant_id END
                WHERE si.active AND s.status <> 'CANCELLED'
                  AND (s.seller_tenant_id = ? OR s.buyer_tenant_id = ?)
                  AND t.weighed_at >= ? AND t.weighed_at < ?
                  %s
                GROUP BY 1, 2
                ORDER BY 1, 2
                """.formatted(key, scopeSql("s.contract_id"));
        List<Row> rows = jdbc.query(sql, (rs, i) -> new Row(rs.getString("k"), rs.getString("dir"), rs.getLong("n"),
                        rs.getBigDecimal("w"), rs.getBigDecimal("sw"), rs.getBigDecimal("a")),
                tid, tid, tid, tid, ts(from), ts(to.plusDays(1)));
        return ApiResponse.ok(rows);
    }

    /** 主管、操作员只统计分配给自己的合同（需求 3.1）。ID 来自数据库的 Long，直接拼接安全。 */
    private String scopeSql(String column) {
        var scope = access.scope();
        if (scope.all()) {
            return "";
        }
        return " AND " + column + " IN (" + scope.idsForQuery().stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(",")) + ")";
    }

    private static Timestamp ts(LocalDate d) {
        return Timestamp.from(TicketService.toInstant(d.atStartOfDay()));
    }
}
