package com.wastelink.statement;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.BizException;
import com.wastelink.common.NoGenerator;
import com.wastelink.common.PageResult;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.SecurityUtils;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.user.AppUserRepository;
import com.wastelink.weighbridge.TicketService;
import com.wastelink.weighbridge.WeighbridgeTicket;
import com.wastelink.weighbridge.WeighbridgeTicketRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 对账单（需求第 10 节）。数字全部由系统按地磅单和已确认的结算单算出，生成时保存快照。
 * 一方生成即视为本方确认，发给合同对方在线确认；对方确认后锁定，对方有异议时写明原因，生成方改正后重新生成。
 */
@Service
public class StatementService {
    static final int MAX_DAYS = 366;

    private final StatementRepository statements;
    private final StatementLogRepository logs;
    private final ContractRepository contracts;
    private final WeighbridgeTicketRepository tickets;
    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final ContractAccess access;
    private final JdbcTemplate jdbc;

    public StatementService(StatementRepository statements, StatementLogRepository logs, ContractRepository contracts,
                            WeighbridgeTicketRepository tickets, TenantRepository tenants, AppUserRepository users,
                            ContractAccess access, JdbcTemplate jdbc) {
        this.statements = statements;
        this.logs = logs;
        this.contracts = contracts;
        this.tickets = tickets;
        this.tenants = tenants;
        this.users = users;
        this.access = access;
        this.jdbc = jdbc;
    }

    private record Settled(String settlementNo, String tierLabel, BigDecimal unitPrice, BigDecimal amount) {
    }

    @Transactional
    public StatementDtos.StatementView generate(Long me, StatementDtos.GenerateRequest req) {
        // 锁住合同行：同一合同的生成请求排队，后到者能查到先生成的那张
        Contract c = contracts.findForUpdate(req.contractId()).filter(access::canSee)
                .orElseThrow(() -> BizException.notFound("合同"));
        if (c.getStatus() == Contract.Status.PENDING) {
            throw BizException.badRequest("合同尚未生效，不能对账");
        }
        if (req.periodEnd().isBefore(req.periodStart())) {
            throw BizException.badRequest("截止日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(req.periodStart(), req.periodEnd()) >= MAX_DAYS) {
            throw BizException.badRequest("一张对账单最长一年，请缩短期间");
        }
        if (statements.countOverlapping(c.getId(), req.periodStart(), req.periodEnd()) > 0) {
            throw BizException.conflict("这份合同在该期间已有待确认或已确认的对账单，期间不能重叠");
        }
        List<WeighbridgeTicket> ts = tickets.findForSettlement(c.getId(),
                TicketService.toInstant(req.periodStart().atStartOfDay()),
                TicketService.toInstant(req.periodEnd().plusDays(1).atStartOfDay()));
        if (ts.isEmpty()) {
            throw BizException.badRequest("该期间这份合同没有过磅记录");
        }
        // 已确认结算单里的地磅单按结算结果列出；其余为未结算（含结算单待确认）
        Map<Long, Settled> settled = new HashMap<>();
        jdbc.query("""
                SELECT si.ticket_id, s.settlement_no, si.tier_label, si.unit_price, si.amount
                FROM settlement_item si JOIN settlement s ON s.id = si.settlement_id
                WHERE si.contract_id = ? AND si.active AND s.status = 'CONFIRMED'
                """, rs -> {
            settled.put(rs.getLong(1), new Settled(rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                    rs.getBigDecimal(5)));
        }, c.getId());

        Statement s = new Statement();
        s.setStatementNo(NoGenerator.next("DZ"));
        s.setContractId(c.getId());
        s.setSellerTenantId(c.getSellerTenantId());
        s.setBuyerTenantId(c.getBuyerTenantId());
        s.setCreatedByTenantId(me);
        s.setPeriodStart(req.periodStart());
        s.setPeriodEnd(req.periodEnd());
        s.setRemark(req.remark() == null || req.remark().isBlank() ? null : req.remark().trim());
        s.setStatus(Statement.Status.PENDING);
        if (me.equals(c.getSellerTenantId())) {
            s.setSellerConfirmedAt(Instant.now());
        } else {
            s.setBuyerConfirmedAt(Instant.now());
        }
        BigDecimal total = BigDecimal.ZERO, sw = BigDecimal.ZERO, amount = BigDecimal.ZERO, uw = BigDecimal.ZERO;
        int sc = 0, uc = 0;
        for (WeighbridgeTicket t : ts) {
            StatementLine l = new StatementLine();
            l.setTicketId(t.getId());
            l.setTicketNo(t.getTicketNo());
            l.setPlateNo(t.getPlateNo());
            l.setWeighedAt(t.getWeighedAt());
            l.setNetWeight(t.getNetWeight());
            Settled x = settled.get(t.getId());
            l.setSettled(x != null);
            total = total.add(t.getNetWeight());
            if (x != null) {
                l.setSettlementNo(x.settlementNo());
                l.setTierLabel(x.tierLabel());
                l.setUnitPrice(x.unitPrice());
                l.setAmount(x.amount());
                sc++;
                sw = sw.add(t.getNetWeight());
                amount = amount.add(x.amount());
            } else {
                uc++;
                uw = uw.add(t.getNetWeight());
            }
            s.getLines().add(l);
        }
        s.setTicketCount(ts.size());
        s.setTotalNetWeight(total);
        s.setSettledCount(sc);
        s.setSettledWeight(sw);
        s.setSettledAmount(amount);
        s.setUnsettledCount(uc);
        s.setUnsettledWeight(uw);
        statements.saveAndFlush(s);
        log(s, me, StatementLog.Action.GENERATED, "期间 " + s.getPeriodStart() + " 至 " + s.getPeriodEnd() + "，"
                + ts.size() + " 车，已结算金额 " + amount.toPlainString() + " 元"
                + (uc > 0 ? "，另有 " + uc + " 车未结算" : "") + "；本方视为已确认", s.getRemark());
        return view(s, me, true);
    }

    /** 合同对方确认：对账单锁定 */
    @Transactional
    public StatementDtos.StatementView confirm(Long id, Long me) {
        Statement s = loadPendingForCounterparty(id, me);
        if (me.equals(s.getSellerTenantId())) {
            s.setSellerConfirmedAt(Instant.now());
        } else {
            s.setBuyerConfirmedAt(Instant.now());
        }
        s.setStatus(Statement.Status.CONFIRMED);
        log(s, me, StatementLog.Action.CONFIRMED, "双方均已确认，对账单锁定", null);
        return view(s, me, true);
    }

    /** 合同对方有异议：写明原因，对账单作废，由生成方改正后重新生成 */
    @Transactional
    public StatementDtos.StatementView dispute(Long id, Long me, String reason) {
        Statement s = loadPendingForCounterparty(id, me);
        s.setStatus(Statement.Status.DISPUTED);
        s.setDisputeReason(reason.trim());
        log(s, me, StatementLog.Action.DISPUTED, "对账单不生效，生成方改正后可重新生成", reason.trim());
        return view(s, me, true);
    }

    /** 生成方在对方确认前撤回 */
    @Transactional
    public StatementDtos.StatementView cancel(Long id, Long me) {
        Statement s = loadForUpdate(id, me);
        requirePending(s);
        if (!me.equals(s.getCreatedByTenantId())) {
            throw BizException.badRequest("只有生成对账单的一方可以撤回");
        }
        s.setStatus(Statement.Status.CANCELLED);
        log(s, me, StatementLog.Action.CANCELLED, null, null);
        return view(s, me, true);
    }

    @Transactional(readOnly = true)
    public StatementDtos.StatementView get(Long id, Long me) {
        return view(load(id, me), me, true);
    }

    @Transactional(readOnly = true)
    public PageResult<StatementDtos.StatementView> search(Long me, Long contractId, Statement.Status status,
                                                          int page, int size) {
        var scope = access.scope();
        var p = statements.searchVisible(me, scope.all(), scope.idsForQuery(), contractId, status,
                PageRequest.of(page, Math.min(size, 100)));
        return PageResult.of(p, s -> view(s, me, false));
    }

    @Transactional(readOnly = true)
    public List<StatementDtos.LogView> logs(Long id, Long me) {
        Statement s = load(id, me);
        Map<Long, String> names = names(s);
        return logs.findByStatementIdOrderByIdAsc(id).stream()
                .map(l -> new StatementDtos.LogView(l.getId(), l.getAction(), l.getAction().label(),
                        names.get(l.getTenantId()), l.getOperator(), l.getDetail(), l.getReason(), l.getCreatedAt()))
                .toList();
    }

    private Statement load(Long id, Long me) {
        return accessible(statements.findById(id), me);
    }

    /** 确认、异议、撤回前先锁行，避免撤回后又被确认 */
    private Statement loadForUpdate(Long id, Long me) {
        return accessible(statements.findForUpdate(id), me);
    }

    private Statement accessible(Optional<Statement> found, Long me) {
        return found.filter(s -> s.isParty(me) && access.scope().allows(s.getContractId()))
                .orElseThrow(() -> BizException.notFound("对账单"));
    }

    private static void requirePending(Statement s) {
        if (s.getStatus() != Statement.Status.PENDING) {
            throw BizException.badRequest("对账单当前状态为“" + s.getStatus().label() + "”，不能操作");
        }
    }

    private Statement loadPendingForCounterparty(Long id, Long me) {
        Statement s = loadForUpdate(id, me);
        requirePending(s);
        if (me.equals(s.getCreatedByTenantId())) {
            throw BizException.badRequest("对账单须由合同对方确认");
        }
        return s;
    }

    private void log(Statement s, Long me, StatementLog.Action action, String detail, String reason) {
        CurrentUser u = SecurityUtils.current();
        String name = users.findById(u.userId()).map(x -> x.getDisplayName() + "（" + x.getUsername() + "）")
                .orElse(u.username());
        StatementLog l = new StatementLog();
        l.setStatementId(s.getId());
        l.setTenantId(me);
        l.setUserId(u.userId());
        l.setOperator(name.length() > 100 ? name.substring(0, 100) : name);
        l.setAction(action);
        l.setDetail(detail);
        l.setReason(reason);
        logs.save(l);
    }

    private Map<Long, String> names(Statement s) {
        return tenants.findAllById(List.of(s.getSellerTenantId(), s.getBuyerTenantId())).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));
    }

    StatementDtos.StatementView view(Statement s, Long me, boolean withLines) {
        Map<Long, String> names = names(s);
        Contract c = contracts.findById(s.getContractId()).orElseThrow();
        boolean awaiting = s.getStatus() == Statement.Status.PENDING && !me.equals(s.getCreatedByTenantId());
        List<StatementDtos.LineView> lines = withLines ? s.getLines().stream()
                .map(l -> new StatementDtos.LineView(l.getTicketNo(), l.getPlateNo(), l.getWeighedAt(),
                        l.getNetWeight(), l.isSettled(), l.getSettlementNo(), l.getTierLabel(), l.getUnitPrice(),
                        l.getAmount())).toList() : null;
        return new StatementDtos.StatementView(s.getId(), s.getStatementNo(), c.getId(), c.getContractNo(), c.getName(),
                s.getSellerTenantId(), names.get(s.getSellerTenantId()), s.getBuyerTenantId(),
                names.get(s.getBuyerTenantId()), names.get(s.getCreatedByTenantId()),
                me.equals(s.getCreatedByTenantId()), s.getPeriodStart(), s.getPeriodEnd(), s.getTicketCount(),
                s.getTotalNetWeight(), s.getSettledCount(), s.getSettledWeight(), s.getSettledAmount(),
                s.getUnsettledCount(), s.getUnsettledWeight(), s.getStatus(), s.getStatus().label(),
                s.getSellerConfirmedAt(), s.getBuyerConfirmedAt(), awaiting, s.getDisputeReason(), s.getRemark(),
                s.getCreatedAt(), lines);
    }
}
