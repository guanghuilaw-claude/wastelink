package com.wastelink.report;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wastelink.common.BusinessException;
import com.wastelink.common.Zones;
import com.wastelink.contract.ContractRepository;
import com.wastelink.contract.ContractType;
import com.wastelink.pricing.PriceTier;
import com.wastelink.pricing.PricingRule;
import com.wastelink.security.CurrentUser;

/**
 * 统计报表：基于结算明细（金额只在结算单里产生），按合作方、月份或热值档位汇总吨数和金额。
 * 时间按地磅单过磅时间（北京时间）。默认只统计已确认的结算单（含申请修改中的）。
 * 按热值档位分组时，未抽检的磅单单独列为“未抽检”。
 */
@Service
public class ReportService {

    public enum GroupBy {
        COUNTERPARTY, MONTH, TIER
    }

    public record Row(String key, String label, long weighbillCount, BigDecimal netTon, BigDecimal rejectedTon,
                      BigDecimal amount) {
    }

    public record Summary(GroupBy groupBy, LocalDate from, LocalDate to, String direction, List<Row> rows, Row total) {
    }

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    private final NamedParameterJdbcTemplate jdbc;
    private final ContractRepository contracts;

    public ReportService(NamedParameterJdbcTemplate jdbc, ContractRepository contracts) {
        this.jdbc = jdbc;
        this.contracts = contracts;
    }

    private record LineRow(long contractId, long counterpartyId, String counterpartyName, Timestamp weighedAt,
                           int lhv, String outcome, BigDecimal netTon, BigDecimal amount) {
    }

    /**
     * @param direction SALES（本企业作为卖方，收入）或 PURCHASES（作为买方，支出）
     */
    @Transactional(readOnly = true)
    public Summary summary(GroupBy groupBy, LocalDate from, LocalDate to, String direction,
                           ContractType contractType, boolean includePending) {
        Long me = CurrentUser.get().requireTenantId();
        if (to.isBefore(from)) {
            throw BusinessException.badRequest("结束日期不能早于开始日期");
        }
        if (from.plusYears(3).isBefore(to)) {
            throw BusinessException.badRequest("统计区间最长 3 年");
        }
        boolean sales = !"PURCHASES".equals(direction);
        String meCol = sales ? "s.seller_tenant_id" : "s.buyer_tenant_id";
        String otherCol = sales ? "s.buyer_tenant_id" : "s.seller_tenant_id";
        String sql = """
                select l.contract_id, %2$s as counterparty_id, t.name as counterparty_name, w.weighed_at,
                       coalesce(l.lhv_kcal, -1), l.outcome, l.net_ton, l.amount
                from settlement_line l
                join settlement s on s.id = l.settlement_id
                join weighbill w on w.id = l.weighbill_id
                join contract c on c.id = l.contract_id
                join tenant t on t.id = %2$s
                where %1$s = :me
                  and l.active
                  and s.status in (:statuses)
                  and w.weighed_at >= :from and w.weighed_at < :to
                  and (cast(:type as varchar) is null or c.contract_type = :type)
                """.formatted(meCol, otherCol);
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("me", me)
                .addValue("statuses", includePending ? List.of("CONFIRMED", "AMENDMENT_REQUESTED", "PENDING_CONFIRM", "DRAFT")
                        : List.of("CONFIRMED", "AMENDMENT_REQUESTED"))
                .addValue("from", Zones.startOf(from))
                .addValue("to", Zones.startOf(to.plusDays(1)))
                .addValue("type", contractType == null ? null : contractType.name());
        List<LineRow> rows = jdbc.query(sql, p, (rs, i) -> new LineRow(rs.getLong(1), rs.getLong(2), rs.getString(3),
                rs.getTimestamp(4), rs.getInt(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8)));

        Map<Long, PricingRule> rules = new HashMap<>();
        Map<String, Acc> groups = new LinkedHashMap<>();
        Acc total = new Acc("TOTAL", "合计", "");
        for (LineRow r : rows) {
            String key;
            String label;
            String sort;
            switch (groupBy) {
                case COUNTERPARTY -> {
                    key = Long.toString(r.counterpartyId());
                    label = r.counterpartyName();
                    sort = label;
                }
                case MONTH -> {
                    key = r.weighedAt().toInstant().atZone(Zones.CN).format(MONTH);
                    label = key;
                    sort = key;
                }
                default -> {
                    if (r.lhv() < 0) {
                        groups.computeIfAbsent("UNSAMPLED", k -> new Acc(k, "未抽检", "~")).add(r);
                        total.add(r);
                        continue;
                    }
                    PricingRule rule = rules.computeIfAbsent(r.contractId(),
                            id -> contracts.findById(id).orElseThrow().toRule());
                    PriceTier tier = rule.tiers().stream().filter(t -> t.contains(r.lhv())).findFirst().orElse(null);
                    key = tier == null ? "NONE" : tier.minKcal() + "-" + tier.maxKcal();
                    label = tier == null ? "无匹配档位" : tier.rangeLabel();
                    sort = String.format("%08d", tier == null || tier.minKcal() == null ? 0 : tier.minKcal());
                }
            }
            groups.computeIfAbsent(key, k -> new Acc(k, label, sort)).add(r);
            total.add(r);
        }
        List<Row> out = new ArrayList<>(groups.values().stream()
                .sorted(Comparator.comparing(a -> a.sort)).map(Acc::toRow).toList());
        return new Summary(groupBy, from, to, sales ? "SALES" : "PURCHASES", out, total.toRow());
    }

    private static final class Acc {
        final String key;
        final String label;
        final String sort;
        long count;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal rejected = BigDecimal.ZERO;
        BigDecimal amount = BigDecimal.ZERO;

        Acc(String key, String label, String sort) {
            this.key = key;
            this.label = label;
            this.sort = sort;
        }

        void add(LineRow r) {
            count++;
            if ("REJECTED".equals(r.outcome())) {
                rejected = rejected.add(r.netTon());
            } else {
                net = net.add(r.netTon());
                if (r.amount() != null) {
                    amount = amount.add(r.amount());
                }
            }
        }

        Row toRow() {
            return new Row(key, label, count, net, rejected, amount);
        }
    }
}
