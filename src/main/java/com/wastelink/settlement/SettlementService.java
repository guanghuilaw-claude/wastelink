package com.wastelink.settlement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wastelink.common.BusinessException;
import com.wastelink.common.PageResult;
import com.wastelink.common.Zones;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.contract.ContractStatus;
import com.wastelink.contract.ContractType;
import com.wastelink.inspection.InspectionReport;
import com.wastelink.inspection.InspectionReportRepository;
import com.wastelink.inspection.ReportStatus;
import com.wastelink.pricing.PriceQuote;
import com.wastelink.pricing.PricingEngine;
import com.wastelink.pricing.PricingRule;
import com.wastelink.security.CurrentUser;
import com.wastelink.settlement.SettlementDtos.GenerateRequest;
import com.wastelink.settlement.SettlementDtos.LineView;
import com.wastelink.settlement.SettlementDtos.SettlementSummary;
import com.wastelink.settlement.SettlementDtos.SettlementView;
import com.wastelink.settlement.SettlementDtos.SkippedWeighbill;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.weighbill.Weighbill;
import com.wastelink.weighbill.WeighbillRepository;

/**
 * 结算：重量取焚烧厂地磅单净重，热值和含水率取已确认的第三方检测报告，按合同价格规则逐张计价。
 * 流程：生成草稿 → （议定档人工填价）→ 提交 → 双方各自确认 → 已确认。
 */
@Service
public class SettlementService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final SettlementRepository settlements;
    private final SettlementLineRepository lines;
    private final ContractRepository contracts;
    private final WeighbillRepository weighbills;
    private final InspectionReportRepository reports;
    private final TenantRepository tenants;

    public SettlementService(SettlementRepository settlements, SettlementLineRepository lines,
                             ContractRepository contracts, WeighbillRepository weighbills,
                             InspectionReportRepository reports, TenantRepository tenants) {
        this.settlements = settlements;
        this.lines = lines;
        this.contracts = contracts;
        this.weighbills = weighbills;
        this.reports = reports;
        this.tenants = tenants;
    }

    // ---------- 查询 ----------

    @Transactional(readOnly = true)
    public PageResult<SettlementSummary> list(Long contractId, SettlementStatus status, int page, int size) {
        Long me = CurrentUser.get().requireTenantId();
        var result = settlements.findForTenant(me, contractId, status,
                PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, String> names = tenantNames(result.getContent().stream()
                .flatMap(s -> Stream.of(s.getSellerTenantId(), s.getBuyerTenantId())).collect(Collectors.toSet()));
        Map<Long, String> nos = contracts.findAllById(result.getContent().stream().map(Settlement::getContractId)
                .collect(Collectors.toSet())).stream().collect(Collectors.toMap(Contract::getId, Contract::getContractNo));
        return PageResult.of(result, s -> new SettlementSummary(s.getId(), s.getSettlementNo(), s.getContractId(),
                nos.get(s.getContractId()), names.get(s.getSellerTenantId()), names.get(s.getBuyerTenantId()),
                s.getPeriodStart(), s.getPeriodEnd(), s.getTotalNetTon(), s.getTotalAmount(), s.getStatus(),
                s.getStatus().label(),
                s.getStatus() == SettlementStatus.PENDING_CONFIRM && !s.confirmedBy(me)));
    }

    @Transactional(readOnly = true)
    public SettlementView get(Long id) {
        return view(load(id, CurrentUser.get().requireTenantId()), List.of());
    }

    // ---------- 生成 ----------

    @Transactional
    public SettlementView generate(GenerateRequest req) {
        CurrentUser cu = CurrentUser.get();
        Long me = cu.requireTenantId();
        if (req.periodEnd().isBefore(req.periodStart())) {
            throw BusinessException.badRequest("结束日期不能早于开始日期");
        }
        Contract c = contracts.findForTenant(req.contractId(), me)
                .orElseThrow(() -> BusinessException.notFound("合同"));
        if (c.getStatus() != ContractStatus.ACTIVE && c.getStatus() != ContractStatus.TERMINATED) {
            throw BusinessException.badRequest("合同未生效，不能结算");
        }
        PricingRule rule = c.toRule();

        List<Weighbill> candidates = weighbills.findForContractInPeriod(c.getId(), Zones.startOf(req.periodStart()),
                        Zones.startOf(req.periodEnd().plusDays(1))).stream()
                .filter(w -> c.getType() == ContractType.SUPPLY ? c.getId().equals(w.getSupplyContractId())
                        : c.getId().equals(w.getPurchaseContractId()))
                .toList();
        Set<Long> alreadySettled = lines.findByContractIdAndWeighbillIdInAndActiveTrue(c.getId(),
                        candidates.stream().map(Weighbill::getId).toList()).stream()
                .map(SettlementLine::getWeighbillId).collect(Collectors.toSet());
        Map<Long, InspectionReport> reportById = reports.findAllById(candidates.stream()
                        .map(Weighbill::getInspectionReportId).filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(InspectionReport::getId, Function.identity()));

        Settlement s = new Settlement(generateNo(), c.getId(), c.getSellerTenantId(), c.getBuyerTenantId(),
                req.periodStart(), req.periodEnd(), me, cu.userId());
        s.setRemark(req.remark());
        List<SkippedWeighbill> skipped = new ArrayList<>();
        for (Weighbill w : candidates) {
            if (alreadySettled.contains(w.getId())) {
                continue;
            }
            InspectionReport r = w.getInspectionReportId() == null ? null : reportById.get(w.getInspectionReportId());
            if (r == null) {
                skipped.add(new SkippedWeighbill(w.getId(), w.getBillNo(), "未关联检测报告"));
                continue;
            }
            if (r.getStatus() != ReportStatus.CONFIRMED) {
                skipped.add(new SkippedWeighbill(w.getId(), w.getBillNo(), "检测报告" + r.getStatus().label()));
                continue;
            }
            PriceQuote q = PricingEngine.quote(rule, r.getLhvKcal(), r.getMoisturePct());
            BigDecimal amount = q.unitPrice() == null ? null : PricingEngine.amount(w.getNetTon(), q.unitPrice());
            s.getLines().add(new SettlementLine(s, w.getId(), c.getId(), w.getNetTon(), r.getLhvKcal(),
                    r.getMoisturePct(), q, amount));
        }
        if (s.getLines().isEmpty()) {
            String why = skipped.isEmpty() ? "该期间没有未结算的地磅单"
                    : "该期间的地磅单都还不能结算（" + skipped.size() + " 张缺少已确认的检测报告）";
            throw BusinessException.badRequest(why);
        }
        s.recalculate();
        settlements.saveAndFlush(s);
        return view(s, skipped);
    }

    // ---------- 修改与流转 ----------

    @Transactional
    public SettlementView setLinePrice(Long id, Long lineId, BigDecimal unitPrice) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("填写议定价格");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.DRAFT, "只有草稿状态的结算单可以填价");
        SettlementLine line = s.getLines().stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> BusinessException.notFound("结算明细"));
        if (line.getOutcome() != PriceQuote.Outcome.NEEDS_PRICE && !line.isManualPrice()) {
            throw BusinessException.badRequest("只有“双方议定”档的明细可以人工填价");
        }
        BigDecimal price = unitPrice.setScale(2, java.math.RoundingMode.HALF_UP);
        line.setManualPrice(price, PricingEngine.amount(line.getNetTon(), price),
                "双方议定价 " + price.toPlainString() + " 元/吨（人工填写）");
        s.recalculate();
        return view(s, List.of());
    }

    @Transactional
    public SettlementView submit(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("提交结算单");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.DRAFT, "只有草稿状态的结算单可以提交");
        long missing = s.linesNeedingPrice();
        if (missing > 0) {
            throw BusinessException.badRequest("还有 " + missing + " 条“双方议定”明细未填价");
        }
        s.submit();
        return view(s, List.of());
    }

    @Transactional
    public SettlementView confirm(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("确认结算单");
        Long me = cu.requireTenantId();
        Settlement s = load(id, me);
        requireStatus(s, SettlementStatus.PENDING_CONFIRM, "结算单未提交或已完成");
        if (s.confirmedBy(me)) {
            throw BusinessException.badRequest("你方已确认，等待对方确认");
        }
        s.confirmBy(me, cu.userId());
        return view(s, List.of());
    }

    @Transactional
    public SettlementView sendBack(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("退回结算单");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.PENDING_CONFIRM, "只有待确认的结算单可以退回");
        s.backToDraft();
        return view(s, List.of());
    }

    @Transactional
    public SettlementView cancel(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("作废结算单");
        Settlement s = load(id, cu.requireTenantId());
        if (s.getStatus() == SettlementStatus.CONFIRMED || s.getStatus() == SettlementStatus.CANCELLED) {
            throw BusinessException.badRequest("结算单" + s.getStatus().label() + "，不能作废");
        }
        s.cancel();
        return view(s, List.of());
    }

    /** 对账用 CSV（UTF-8 带 BOM，Excel 可直接打开）。 */
    @Transactional(readOnly = true)
    public String exportCsv(Long id) {
        SettlementView v = get(id);
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("结算单号,").append(v.settlementNo()).append('\n');
        sb.append("合同编号,").append(v.contractNo()).append('\n');
        sb.append("卖方,").append(csv(v.sellerName())).append('\n');
        sb.append("买方,").append(csv(v.buyerName())).append('\n');
        sb.append("结算期间,").append(v.periodStart()).append(" 至 ").append(v.periodEnd()).append('\n');
        sb.append("状态,").append(v.statusLabel()).append("\n\n");
        sb.append("磅单号,车牌号,过磅时间,净重(吨),低位热值(大卡),含水率(%),结论,档位单价(元/吨),降价比例,结算单价(元/吨),金额(元),说明\n");
        DateTimeFormatter tf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        for (LineView l : v.lines()) {
            sb.append(csv(l.billNo())).append(',').append(csv(l.plateNo())).append(',')
                    .append(l.weighedAt().atZoneSameInstant(Zones.CN).format(tf)).append(',')
                    .append(l.netTon().toPlainString()).append(',').append(l.lhvKcal()).append(',')
                    .append(l.moisturePct().toPlainString()).append(',').append(l.outcomeLabel()).append(',')
                    .append(str(l.basePrice())).append(',')
                    .append(l.discountRate() == null ? "" : l.discountRate().movePointRight(2).stripTrailingZeros().toPlainString() + "%")
                    .append(',').append(str(l.unitPrice())).append(',').append(str(l.amount())).append(',')
                    .append(csv(l.note())).append('\n');
        }
        sb.append("\n计价吨数,").append(v.totalNetTon().toPlainString()).append('\n');
        sb.append("拒收吨数,").append(v.rejectedNetTon().toPlainString()).append('\n');
        sb.append("合计金额(元),").append(v.totalAmount().toPlainString()).append('\n');
        return sb.toString();
    }

    // ---------- 内部 ----------

    private Settlement load(Long id, Long me) {
        return settlements.findForTenant(id, me).orElseThrow(() -> BusinessException.notFound("结算单"));
    }

    private static void requireStatus(Settlement s, SettlementStatus expected, String message) {
        if (s.getStatus() != expected) {
            throw BusinessException.badRequest(message);
        }
    }

    private static String generateNo() {
        return "JS" + LocalDate.now().format(NO_FORMAT)
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private Map<Long, String> tenantNames(Set<Long> ids) {
        return tenants.findAllById(ids).stream().collect(Collectors.toMap(Tenant::getId, Tenant::getName));
    }

    private SettlementView view(Settlement s, List<SkippedWeighbill> skipped) {
        Contract c = contracts.findById(s.getContractId()).orElseThrow();
        Map<Long, String> names = tenantNames(new HashSet<>(List.of(s.getSellerTenantId(), s.getBuyerTenantId())));
        Map<Long, Weighbill> ws = weighbills.findByIdIn(s.getLines().stream().map(SettlementLine::getWeighbillId)
                .toList()).stream().collect(Collectors.toMap(Weighbill::getId, Function.identity()));
        List<LineView> lineViews = s.getLines().stream().map(l -> {
            Weighbill w = ws.get(l.getWeighbillId());
            return new LineView(l.getId(), l.getWeighbillId(), w.getBillNo(), w.getPlateNo(), w.getWeighedAt(),
                    l.getNetTon(), l.getLhvKcal(), l.getMoisturePct(), l.getOutcome(),
                    SettlementDtos.outcomeLabel(l.getOutcome()), l.getBasePrice(), l.getDiscountRate(),
                    l.getUnitPrice(), l.getAmount(), l.isManualPrice(), l.getNote());
        }).toList();
        return new SettlementView(s.getId(), s.getSettlementNo(), c.getId(), c.getContractNo(), c.getType().label(),
                s.getSellerTenantId(), names.get(s.getSellerTenantId()), s.getBuyerTenantId(),
                names.get(s.getBuyerTenantId()), s.getPeriodStart(), s.getPeriodEnd(), s.getTotalNetTon(),
                s.getRejectedNetTon(), s.getTotalAmount(), s.getStatus(), s.getStatus().label(),
                s.getSellerConfirmedAt(), s.getBuyerConfirmedAt(), s.linesNeedingPrice(), s.getRemark(),
                s.getCreatedAt(), lineViews, skipped);
    }

    private static String str(BigDecimal v) {
        return v == null ? "" : v.toPlainString();
    }

    private static String csv(String v) {
        if (v == null) {
            return "";
        }
        return v.contains(",") || v.contains("\"") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
