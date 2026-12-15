package com.wastelink.settlement;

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
import com.wastelink.tenant.TenantRepository;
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

    public SettlementService(SettlementRepository settlements, ContractRepository contracts,
                             WeighbridgeTicketRepository tickets, QualityReportRepository reports,
                             TenantRepository tenants, JdbcTemplate jdbc) {
        this.settlements = settlements;
        this.contracts = contracts;
        this.tickets = tickets;
        this.reports = reports;
        this.tenants = tenants;
        this.jdbc = jdbc;
    }

    /**
     * 按合同和期间生成结算单。纳入条件：期间内过磅、尚未进入该合同的有效结算单。
     * 有已确认报告的按报告计价；没有报告或报告被退回的按未抽检计价；报告待确认的暂不结算，在 skipped 中列出。
     */
    @Transactional
    public SettlementDtos.SettlementView generate(Long myTenantId, SettlementDtos.GenerateRequest req) {
        Contract c = contracts.findById(req.contractId()).filter(x -> x.isParty(myTenantId))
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
                // 没有报告，或报告被退回：按未抽检处理
                i.apply(PricingEngine.quoteUnsampled(c.getUnsampledPrice(), t.getNetWeight()));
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
        return view(s, myTenantId, skipped);
    }

    /** 待定价明细（“双方议定”档、未约定单价的未抽检车次）填写单价；含水率扣减照常计算，未抽检不扣。 */
    @Transactional
    public SettlementDtos.SettlementView setNegotiatedPrice(Long id, Long itemId, Long myTenantId,
                                                            SettlementDtos.PriceRequest req) {
        Settlement s = loadPending(id, myTenantId);
        SettlementItem i = s.getItems().stream().filter(x -> x.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> BizException.notFound("结算明细"));
        if (i.getResult() == Quote.Result.REJECTED) {
            throw BizException.badRequest("拒收明细不能填写单价");
        }
        if (i.getResult() == Quote.Result.PRICED && !PricingEngine.isManual(i.toQuote())) {
            throw BizException.badRequest("该明细已按合同价格计价，不能改价");
        }
        // 从原始报价（未议价）重新计算，避免重复扣减
        Quote base = new Quote(Quote.Result.NEGOTIATION, i.getTierLabel(), null, i.getDeductionRate(), null,
                null, null);
        i.apply(PricingEngine.quoteNegotiated(base, req.basePrice(), i.getNetWeight()));
        s.recalcTotals();
        s.markEditedBy(myTenantId);
        return view(s, myTenantId, List.of());
    }

    @Transactional
    public SettlementDtos.SettlementView confirm(Long id, Long myTenantId) {
        Settlement s = loadPending(id, myTenantId);
        if (s.hasNegotiation()) {
            throw BizException.badRequest("还有待定价的明细（双方议定档或未抽检）未填写单价，不能确认");
        }
        if (myTenantId.equals(s.getSellerTenantId())) {
            s.setSellerConfirmed(true);
        } else {
            s.setBuyerConfirmed(true);
        }
        if (s.isSellerConfirmed() && s.isBuyerConfirmed()) {
            s.setStatus(Settlement.Status.CONFIRMED);
        }
        return view(s, myTenantId, List.of());
    }

    /** 作废待确认的结算单，其中的地磅单可重新结算。已确认的结算单不能作废。 */
    @Transactional
    public SettlementDtos.SettlementView cancel(Long id, Long myTenantId) {
        Settlement s = loadPending(id, myTenantId);
        s.setStatus(Settlement.Status.CANCELLED);
        s.setSellerConfirmed(false);
        s.setBuyerConfirmed(false);
        s.getItems().forEach(i -> i.setActive(false));
        return view(s, myTenantId, List.of());
    }

    @Transactional(readOnly = true)
    public SettlementDtos.SettlementView get(Long id, Long myTenantId) {
        return view(load(id, myTenantId), myTenantId, List.of());
    }

    @Transactional(readOnly = true)
    public PageResult<SettlementDtos.SettlementView> search(Long myTenantId, Long contractId, Settlement.Status status,
                                                            int page, int size) {
        var p = settlements.searchVisible(myTenantId, contractId, status, PageRequest.of(page, Math.min(size, 100)));
        return PageResult.of(p, s -> summary(s, myTenantId));
    }

    private Settlement load(Long id, Long myTenantId) {
        return settlements.findById(id).filter(s -> s.isParty(myTenantId))
                .orElseThrow(() -> BizException.notFound("结算单"));
    }

    private Settlement loadPending(Long id, Long myTenantId) {
        Settlement s = load(id, myTenantId);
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
        return new SettlementDtos.SettlementView(s.getId(), s.getSettlementNo(), c.getId(), c.getContractNo(),
                c.getName(), s.getSellerTenantId(), names.get(s.getSellerTenantId()), s.getBuyerTenantId(),
                names.get(s.getBuyerTenantId()), s.getPeriodStart(), s.getPeriodEnd(), s.getTotalNetWeight(),
                s.getSettledWeight(), s.getTotalAmount(), s.getStatus(), s.getStatus().label(),
                s.isSellerConfirmed(), s.isBuyerConfirmed(), awaiting, negotiation, s.getRemark(), s.getCreatedAt(),
                items, skipped);
    }
}
