package com.wastelink.settlement;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.BizException;
import com.wastelink.common.NoGenerator;
import com.wastelink.common.PageResult;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.pricing.PricingEngine;
import com.wastelink.pricing.PricingRules;
import com.wastelink.pricing.Quote;
import com.wastelink.quality.QualityReport;
import com.wastelink.quality.QualityReportRepository;
import com.wastelink.tenant.Tenant;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.SecurityUtils;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.user.AppUserRepository;
import com.wastelink.weighbridge.TicketService;
import com.wastelink.weighbridge.WeighbridgeTicket;
import com.wastelink.weighbridge.WeighbridgeTicketRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SettlementService {
    private final SettlementRepository settlements;
    private final ContractRepository contracts;
    private final WeighbridgeTicketRepository tickets;
    private final QualityReportRepository reports;
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final SettlementLogRepository logs;
    private final AppUserRepository users;

    private final ContractAccess access;

    public SettlementService(SettlementRepository settlements, ContractRepository contracts,
                             WeighbridgeTicketRepository tickets, QualityReportRepository reports,
                             TenantRepository tenants, JdbcTemplate jdbc, SettlementLogRepository logs,
                             AppUserRepository users,
            ContractAccess access) {
        this.access = access;
        this.logs = logs;
        this.users = users;
        this.settlements = settlements;
        this.contracts = contracts;
        this.tickets = tickets;
        this.reports = reports;
        this.tenants = tenants;
        this.jdbc = jdbc;
    }

    /**
     * 按合同和期间生成结算单。纳入条件：期间内过磅、尚未进入该合同的有效结算单。
     * 有已确认报告的按报告计价；没有报告或报告被退回的视为合格、按合同合格单价计价；报告待确认的暂不结算，在 skipped 中列出。
     */
    @Transactional
    public SettlementDtos.SettlementView generate(Long myTenantId, SettlementDtos.GenerateRequest req) {
        Contract c = contracts.findById(req.contractId()).filter(access::canSee)
                .orElseThrow(() -> BizException.notFound("合同"));
        if (c.getStatus() == Contract.Status.PENDING) {
            throw BizException.badRequest("合同尚未生效，不能结算");
        }
        if (req.periodEnd().isBefore(req.periodStart())) {
            throw BizException.badRequest("结算截止日期不能早于开始日期");
        }
        List<WeighbridgeTicket> candidates = tickets.findForSettlement(c.getId(),
                TicketService.toInstant(req.periodStart().atStartOfDay()),
                TicketService.toInstant(req.periodEnd().plusDays(1).atStartOfDay()));
        Set<Long> alreadySettled = new HashSet<>(jdbc.queryForList(
                "SELECT ticket_id FROM settlement_item WHERE contract_id = ? AND active", Long.class, c.getId()));
        Map<Long, QualityReport> rs = reports.findAllById(candidates.stream().map(WeighbridgeTicket::getQualityReportId)
                        .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(QualityReport::getId, Function.identity()));

        Settlement s = new Settlement();
        s.setSettlementNo(NoGenerator.next("JS"));
        s.setContractId(c.getId());
        s.setSellerTenantId(c.getSellerTenantId());
        s.setBuyerTenantId(c.getBuyerTenantId());
        s.setCreatedByTenantId(myTenantId);
        s.setPeriodStart(req.periodStart());
        s.setPeriodEnd(req.periodEnd());
        s.setStatus(Settlement.Status.PENDING);
        s.setRemark(req.remark());

        PricingRules rules = c.toRules();
        List<SettlementDtos.Skipped> skipped = new ArrayList<>();
        for (WeighbridgeTicket t : candidates) {
            if (alreadySettled.contains(t.getId())) {
                continue;
            }
            QualityReport r = t.getQualityReportId() == null ? null : rs.get(t.getQualityReportId());
            if (r != null && r.getStatus() == QualityReport.Status.PENDING) {
                // 报告待确认：本次不结算，确认后再结（需求 6.5）
                skipped.add(new SettlementDtos.Skipped(t.getTicketNo(),
                        "检测报告 " + r.getReportNo() + " 待焚烧厂确认"));
                continue;
            }
            SettlementItem i = new SettlementItem();
            i.setSettlement(s);
            i.setTicketId(t.getId());
            i.setContractId(c.getId());
            i.setNetWeight(t.getNetWeight());
            if (r != null && r.getStatus() == QualityReport.Status.CONFIRMED) {
                i.setCalorificValue(r.getCalorificValue());
                i.setMoisture(r.getMoisture());
                i.apply(PricingEngine.quote(rules, r.getCalorificValue(), r.getMoisture(), t.getNetWeight()));
            } else {
                // 没有报告，或报告被退回：未抽检视为合格，按合同合格单价计价
                i.apply(PricingEngine.quoteUnsampled(c.getQualifiedPrice(), t.getNetWeight()));
            }
            s.getItems().add(i);
        }
        if (s.getItems().isEmpty()) {
            String why = skipped.isEmpty() ? "该期间没有待结算的地磅单"
                    : "该期间没有可结算的地磅单：" + skipped.size() + " 张的检测报告待确认";
            throw BizException.badRequest(why);
        }
        s.recalcTotals();
        s.markEditedBy(myTenantId);
        settlements.saveAndFlush(s);
        log(s, myTenantId, SettlementLog.Action.GENERATED, "期间 " + s.getPeriodStart() + " 至 " + s.getPeriodEnd()
                + "，" + s.getItems().size() + " 车，金额 " + s.getTotalAmount().toPlainString() + " 元"
                + selfConfirmNote(s, myTenantId), req.remark());
        return view(s, myTenantId, skipped);
    }

    /**
     * 人工填写或改动明细单价（需求 6.5、6.6）。
     * 待定价明细（“双方议定”档、早先未填合格单价的合同里的未抽检车次）直接填写；改动按规则算出的单价须写明原因。
     * 含水率扣减照常计算，未抽检不扣。
     */
    @Transactional
    public SettlementDtos.SettlementView setPrice(Long id, Long itemId, Long myTenantId,
                                                 SettlementDtos.PriceRequest req) {
        Settlement s = loadPending(id, myTenantId);
        SettlementItem i = s.getItems().stream().filter(x -> x.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> BizException.notFound("结算明细"));
        if (i.getResult() == Quote.Result.REJECTED) {
            throw BizException.badRequest("拒收明细不能填写单价");
        }
        Quote before = i.toQuote();
        boolean override = before.result() == Quote.Result.PRICED && (!PricingEngine.isManual(before)
                || PricingEngine.NOTE_OVERRIDDEN.equals(before.note()));
        String reason = req.reason() == null || req.reason().isBlank() ? null : req.reason().trim();
        if (override && reason == null) {
            throw BizException.badRequest("改动按规则算出的单价，须写明原因");
        }
        // 从原始报价（未议价）重新计算，避免重复扣减
        Quote base = new Quote(Quote.Result.NEGOTIATION, i.getTierLabel(), null, i.getDeductionRate(), null,
                null, null);
        i.apply(PricingEngine.quoteNegotiated(base, req.basePrice(), i.getNetWeight()));
        if (override) {
            i.setNote(PricingEngine.NOTE_OVERRIDDEN);
        }
        s.recalcTotals();
        s.markEditedBy(myTenantId);
        s.setRevision(s.getRevision() + 1);
        String ticketNo = tickets.findById(i.getTicketId()).map(WeighbridgeTicket::getTicketNo).orElse("");
        log(s, myTenantId, override ? SettlementLog.Action.OVERRIDDEN : SettlementLog.Action.PRICED,
                ticketNo + " 单价 " + plain(before.unitPrice()) + " → " + plain(i.getUnitPrice()) + " 元/吨，金额 "
                        + plain(before.amount()) + " → " + plain(i.getAmount()) + " 元" + selfConfirmNote(s, myTenantId),
                reason);
        return view(s, myTenantId, List.of());
    }

    /** 生成或修改的一方视为已确认（无待定价明细时），记录里写明 */
    private static String selfConfirmNote(Settlement s, Long me) {
        boolean mine = me.equals(s.getSellerTenantId()) ? s.isSellerConfirmed() : s.isBuyerConfirmed();
        return mine ? "；本方视为已确认" : "";
    }

    private static String plain(java.math.BigDecimal v) {
        return v == null ? "未定" : v.toPlainString();
    }

    @Transactional
    public SettlementDtos.SettlementView confirm(Long id, Long myTenantId, Integer revision) {
        Settlement s = loadPending(id, myTenantId);
        if (s.hasNegotiation()) {
            throw BizException.badRequest("还有待定价的明细（双方议定档或未抽检）未填写单价，不能确认");
        }
        if (revision == null || revision != s.getRevision()) {
            throw BizException.conflict("结算单内容已有修改，请刷新核对后再确认");
        }
        if (myTenantId.equals(s.getSellerTenantId())) {
            s.setSellerConfirmed(true);
        } else {
            s.setBuyerConfirmed(true);
        }
        boolean done = s.isSellerConfirmed() && s.isBuyerConfirmed();
        if (done) {
            s.setStatus(Settlement.Status.CONFIRMED);
            s.setConfirmedOnce(true);
        }
        log(s, myTenantId, SettlementLog.Action.CONFIRMED, done ? "双方均已确认，结算单生效" : "等待对方确认", null);
        return view(s, myTenantId, List.of());
    }

    /** 作废从未确认过的结算单，其中的地磅单可重新结算。确认过的结算单不能作废（需求 6.6）。 */
    @Transactional
    public SettlementDtos.SettlementView cancel(Long id, Long myTenantId) {
        Settlement s = loadPending(id, myTenantId);
        if (s.isConfirmedOnce()) {
            throw BizException.badRequest("已确认过的结算单不能作废，请修改后由双方重新确认");
        }
        s.setStatus(Settlement.Status.CANCELLED);
        s.setSellerConfirmed(false);
        s.setBuyerConfirmed(false);
        s.getItems().forEach(i -> i.setActive(false));
        log(s, myTenantId, SettlementLog.Action.CANCELLED, "地磅单可重新结算", null);
        return view(s, myTenantId, List.of());
    }

    /** 已确认的结算单申请修改，须写明原因，由合同另一方同意（需求 6.6）。 */
    @Transactional
    public SettlementDtos.SettlementView requestChange(Long id, Long myTenantId, String reason) {
        Settlement s = loadForUpdate(id, myTenantId);
        if (s.getStatus() != Settlement.Status.CONFIRMED) {
            throw BizException.badRequest("只有已确认的结算单需要申请修改；待确认的结算单可以直接修改");
        }
        if (s.hasOpenChangeRequest()) {
            throw BizException.conflict("该结算单已有待处理的修改申请");
        }
        s.setChangeRequestedByTenantId(myTenantId);
        s.setChangeReason(reason.trim());
        s.setChangeRequestedAt(java.time.Instant.now());
        log(s, myTenantId, SettlementLog.Action.CHANGE_REQUESTED, "等待对方同意", reason.trim());
        return view(s, myTenantId, List.of());
    }

    /** 对方同意：结算单回到待确认，原有双方确认作废。 */
    @Transactional
    public SettlementDtos.SettlementView approveChange(Long id, Long myTenantId) {
        Settlement s = loadChangeRequestForMe(id, myTenantId);
        String reason = s.getChangeReason();
        s.clearChangeRequest();
        s.setStatus(Settlement.Status.PENDING);
        s.setSellerConfirmed(false);
        s.setBuyerConfirmed(false);
        s.setRevision(s.getRevision() + 1);
        log(s, myTenantId, SettlementLog.Action.CHANGE_APPROVED, "结算单回到待确认，原有双方确认作废", reason);
        return view(s, myTenantId, List.of());
    }

    /** 对方不同意：结算单保持已确认。 */
    @Transactional
    public SettlementDtos.SettlementView rejectChange(Long id, Long myTenantId, String reason) {
        Settlement s = loadChangeRequestForMe(id, myTenantId);
        s.clearChangeRequest();
        log(s, myTenantId, SettlementLog.Action.CHANGE_REJECTED, "结算单保持已确认",
                reason == null || reason.isBlank() ? null : reason.trim());
        return view(s, myTenantId, List.of());
    }

    @Transactional(readOnly = true)
    public List<SettlementDtos.LogView> logs(Long id, Long myTenantId) {
        Settlement s = load(id, myTenantId);
        Map<Long, String> names = tenants.findAllById(List.of(s.getSellerTenantId(), s.getBuyerTenantId())).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));
        return logs.findBySettlementIdOrderByIdAsc(id).stream()
                .map(l -> new SettlementDtos.LogView(l.getId(), l.getAction(), l.getAction().label(),
                        names.get(l.getTenantId()), l.getOperator(), l.getDetail(), l.getReason(), l.getCreatedAt()))
                .toList();
    }

    private Settlement loadChangeRequestForMe(Long id, Long myTenantId) {
        Settlement s = loadForUpdate(id, myTenantId);
        if (!s.hasOpenChangeRequest()) {
            throw BizException.badRequest("该结算单没有待处理的修改申请");
        }
        if (myTenantId.equals(s.getChangeRequestedByTenantId())) {
            throw BizException.badRequest("修改申请须由合同另一方处理");
        }
        return s;
    }

    private void log(Settlement s, Long myTenantId, SettlementLog.Action action, String detail, String reason) {
        CurrentUser u = SecurityUtils.current();
        String name = users.findById(u.userId()).map(x -> x.getDisplayName() + "（" + x.getUsername() + "）")
                .orElse(u.username());
        SettlementLog l = new SettlementLog();
        l.setSettlementId(s.getId());
        l.setTenantId(myTenantId);
        l.setUserId(u.userId());
        l.setOperator(name.length() > 100 ? name.substring(0, 100) : name);
        l.setAction(action);
        l.setDetail(detail);
        l.setReason(reason);
        logs.save(l);
    }

    @Transactional(readOnly = true)
    public SettlementDtos.SettlementView get(Long id, Long myTenantId) {
        return view(load(id, myTenantId), myTenantId, List.of());
    }

    @Transactional(readOnly = true)
    public PageResult<SettlementDtos.SettlementView> search(Long myTenantId, Long contractId, Settlement.Status status,
                                                            int page, int size) {
        var scope = access.scope();
        var p = settlements.searchVisible(myTenantId, scope.all(), scope.idsForQuery(), contractId, status, PageRequest.of(page, Math.min(size, 100)));
        return PageResult.of(p, s -> summary(s, myTenantId));
    }

    private Settlement load(Long id, Long myTenantId) {
        return accessible(settlements.findById(id), myTenantId);
    }

    // 先锁定结算单，再读取状态和明细，避免并发确认、改价、作废相互覆盖。
    private Settlement loadForUpdate(Long id, Long myTenantId) {
        return accessible(settlements.findForUpdate(id), myTenantId);
    }

    private Settlement accessible(java.util.Optional<Settlement> result, Long myTenantId) {
        return result.filter(s -> s.isParty(myTenantId) && access.scope().allows(s.getContractId()))
                .orElseThrow(() -> BizException.notFound("结算单"));
    }

    private Settlement loadPending(Long id, Long myTenantId) {
        Settlement s = loadForUpdate(id, myTenantId);
        if (s.getStatus() != Settlement.Status.PENDING) {
            throw BizException.badRequest("结算单当前状态为“" + s.getStatus().label() + "”，不能操作");
        }
        return s;
    }

    private SettlementDtos.SettlementView summary(Settlement s, Long me) {
        return build(s, me, null, List.of());
    }

    private SettlementDtos.SettlementView view(Settlement s, Long me, List<SettlementDtos.Skipped> skipped) {
        Map<Long, WeighbridgeTicket> ts = tickets.findAllById(
                        s.getItems().stream().map(SettlementItem::getTicketId).toList()).stream()
                .collect(Collectors.toMap(WeighbridgeTicket::getId, Function.identity()));
        List<SettlementDtos.ItemView> items = s.getItems().stream().map(i -> {
            WeighbridgeTicket t = ts.get(i.getTicketId());
            return new SettlementDtos.ItemView(i.getId(), i.getTicketId(), t.getTicketNo(), t.getPlateNo(),
                    t.getWeighedAt(), i.getNetWeight(), i.getCalorificValue(), i.getMoisture(), i.getTierLabel(),
                    i.getBasePrice(), i.getDeductionRate(), i.getUnitPrice(), i.getAmount(), i.getResult(),
                    i.getNote());
        }).toList();
        return build(s, me, items, skipped);
    }

    private SettlementDtos.SettlementView build(Settlement s, Long me, List<SettlementDtos.ItemView> items,
                                                List<SettlementDtos.Skipped> skipped) {
        Map<Long, String> names = tenants.findAllById(List.of(s.getSellerTenantId(), s.getBuyerTenantId())).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));
        Contract c = contracts.findById(s.getContractId()).orElseThrow();
        boolean awaiting = s.getStatus() == Settlement.Status.PENDING
                && (me.equals(s.getSellerTenantId()) ? !s.isSellerConfirmed() : !s.isBuyerConfirmed());
        int negotiation = (int) s.getItems().stream().filter(i -> i.getResult() == Quote.Result.NEGOTIATION).count();
        Long requester = s.getChangeRequestedByTenantId();
        var change = requester == null ? null : new SettlementDtos.ChangeRequest(names.get(requester),
                requester.equals(me), s.getChangeReason(), s.getChangeRequestedAt());
        return new SettlementDtos.SettlementView(s.getId(), s.getSettlementNo(), c.getId(), c.getContractNo(),
                c.getName(), s.getSellerTenantId(), names.get(s.getSellerTenantId()), s.getBuyerTenantId(),
                names.get(s.getBuyerTenantId()), s.getPeriodStart(), s.getPeriodEnd(), s.getTotalNetWeight(),
                s.getSettledWeight(), s.getTotalAmount(), s.getStatus(), s.getStatus().label(),
                s.isSellerConfirmed(), s.isBuyerConfirmed(), awaiting, negotiation, s.isConfirmedOnce(), s.getRevision(), change,
                s.getRemark(), s.getCreatedAt(), items, skipped);
    }
}
