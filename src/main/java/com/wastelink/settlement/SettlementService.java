package com.wastelink.settlement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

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
import com.wastelink.settlement.SettlementDtos.LogView;
import com.wastelink.settlement.SettlementDtos.SettlementSummary;
import com.wastelink.settlement.SettlementDtos.SettlementView;
import com.wastelink.settlement.SettlementDtos.SkippedWeighbill;
import com.wastelink.tenant.AppUser;
import com.wastelink.tenant.AppUserRepository;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.weighbill.Weighbill;
import com.wastelink.weighbill.WeighbillRepository;

/**
 * 结算：重量取焚烧厂地磅单净重。检测为抽检：关联了已确认检测报告的磅单按报告热值、含水率套合同价格规则；
 * 未抽检的磅单视为合格（不拒收、不扣含水率），按合同约定的合格单价计价。
 *
 * <p>流程：生成草稿 →（填价、移除明细、修正磅单）→ 提交（按最新数据重算）→ 双方各自确认 → 已确认。
 * 已确认的结算单不能作废；如需修改，一方申请、另一方同意后回到草稿，改完再由双方重新确认。
 */
@Service
public class SettlementService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final Map<String, String> ACTION_LABELS = Map.ofEntries(
            Map.entry("GENERATE", "生成结算单"),
            Map.entry("SET_PRICE", "人工填价"),
            Map.entry("REMOVE_LINE", "移除明细"),
            Map.entry("SUBMIT", "提交确认"),
            Map.entry("CONFIRM", "确认"),
            Map.entry("SEND_BACK", "退回草稿"),
            Map.entry("CANCEL", "作废"),
            Map.entry("REQUEST_AMENDMENT", "申请修改"),
            Map.entry("APPROVE_AMENDMENT", "同意修改"),
            Map.entry("REJECT_AMENDMENT", "不同意修改"),
            Map.entry("WITHDRAW_AMENDMENT", "撤回修改申请"));

    private final SettlementRepository settlements;
    private final SettlementLineRepository lines;
    private final SettlementLogRepository logs;
    private final ContractRepository contracts;
    private final WeighbillRepository weighbills;
    private final InspectionReportRepository reports;
    private final TenantRepository tenants;
    private final AppUserRepository users;

    public SettlementService(SettlementRepository settlements, SettlementLineRepository lines,
                             SettlementLogRepository logs, ContractRepository contracts,
                             WeighbillRepository weighbills, InspectionReportRepository reports,
                             TenantRepository tenants, AppUserRepository users) {
        this.settlements = settlements;
        this.lines = lines;
        this.logs = logs;
        this.contracts = contracts;
        this.weighbills = weighbills;
        this.reports = reports;
        this.tenants = tenants;
        this.users = users;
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
                s.getStatus().label(), awaitingAction(s, me)));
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
        Map<Long, InspectionReport> reportById = reportsOf(candidates);

        Settlement s = new Settlement(generateNo(), c.getId(), c.getSellerTenantId(), c.getBuyerTenantId(),
                req.periodStart(), req.periodEnd(), me, cu.userId());
        s.setRemark(req.remark());
        List<SkippedWeighbill> skipped = new ArrayList<>();
        for (Weighbill w : candidates) {
            if (alreadySettled.contains(w.getId())) {
                continue;
            }
            InspectionReport r = reportById.get(w.getInspectionReportId());
            if (r != null && r.getStatus() == ReportStatus.PENDING) {
                skipped.add(new SkippedWeighbill(w.getId(), w.getBillNo(),
                        "关联的检测报告待焚烧厂确认，确认或驳回后再结算"));
                continue;
            }
            SettlementLine line = new SettlementLine(s, w.getId(), c.getId());
            price(line, w, r, c, rule);
            s.getLines().add(line);
        }
        if (s.getLines().isEmpty()) {
            String why = skipped.isEmpty() ? "该期间没有未结算的地磅单"
                    : "该期间的地磅单都还不能结算（" + skipped.size() + " 张的检测报告待确认）";
            throw BusinessException.badRequest(why);
        }
        s.recalculate();
        settlements.saveAndFlush(s);
        log(s, cu, "GENERATE", s.getLines().size() + " 张磅单，合计 " + s.getTotalAmount().toPlainString() + " 元");
        return view(s, skipped);
    }

    // ---------- 草稿修改 ----------

    @Transactional
    public SettlementView setLinePrice(Long id, Long lineId, BigDecimal unitPrice, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("人工填价");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.DRAFT, "只有草稿状态的结算单可以填价");
        SettlementLine line = findLine(s, lineId);
        boolean overridesRule = line.getOutcome() != PriceQuote.Outcome.NEEDS_PRICE && !line.isManualPrice();
        if (overridesRule && !StringUtils.hasText(reason)) {
            throw BusinessException.badRequest("改动按规则算出的价格时，请填写原因");
        }
        BigDecimal price = unitPrice.setScale(2, RoundingMode.HALF_UP);
        String note = "人工填价 " + price.toPlainString() + " 元/吨" + (StringUtils.hasText(reason) ? "：" + reason.trim() : "");
        BigDecimal old = line.getUnitPrice();
        line.setManualPrice(price, note);
        s.recalculate();
        log(s, cu, "SET_PRICE", billNo(line) + "：" + (old == null ? "未定价" : old.toPlainString()) + " → "
                + price.toPlainString() + " 元/吨" + (StringUtils.hasText(reason) ? "（" + reason.trim() + "）" : ""));
        return view(s, List.of());
    }

    /** 从草稿中移除一张磅单，该磅单可进入以后的结算单。 */
    @Transactional
    public SettlementView removeLine(Long id, Long lineId, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("移除结算明细");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.DRAFT, "只有草稿状态的结算单可以移除明细");
        SettlementLine line = findLine(s, lineId);
        if (s.getLines().size() == 1) {
            throw BusinessException.badRequest("结算单至少保留一条明细");
        }
        String bill = billNo(line);
        s.getLines().remove(line);
        s.recalculate();
        log(s, cu, "REMOVE_LINE", bill + "：" + reason);
        return view(s, List.of());
    }

    // ---------- 流转 ----------

    /** 提交前按最新的磅单净重和检测报告重新计价（草稿期间磅单可能被修正、报告可能被确认或驳回）。 */
    @Transactional
    public SettlementView submit(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("提交结算单");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.DRAFT, "只有草稿状态的结算单可以提交");
        Contract c = contracts.findById(s.getContractId()).orElseThrow();
        PricingRule rule = c.toRule();
        Map<Long, Weighbill> ws = weighbillsOf(s);
        Map<Long, InspectionReport> rs = reportsOf(ws.values());
        for (SettlementLine line : s.getLines()) {
            Weighbill w = ws.get(line.getWeighbillId());
            InspectionReport r = rs.get(w.getInspectionReportId());
            if (r != null && r.getStatus() == ReportStatus.PENDING) {
                throw BusinessException.badRequest("磅单 " + w.getBillNo() + " 关联的检测报告待确认，请先确认或驳回");
            }
            price(line, w, r, c, rule);
        }
        s.recalculate();
        long missing = s.linesNeedingPrice();
        if (missing > 0) {
            throw BusinessException.badRequest("还有 " + missing + " 条明细未定价（双方议定档）");
        }
        s.submit();
        log(s, cu, "SUBMIT", "合计 " + s.getTotalAmount().toPlainString() + " 元");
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
        log(s, cu, "CONFIRM", s.getStatus() == SettlementStatus.CONFIRMED ? "双方均已确认" : null);
        return view(s, List.of());
    }

    @Transactional
    public SettlementView sendBack(Long id, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("退回结算单");
        Settlement s = load(id, cu.requireTenantId());
        requireStatus(s, SettlementStatus.PENDING_CONFIRM, "只有待确认的结算单可以退回");
        s.backToDraft();
        log(s, cu, "SEND_BACK", reason);
        return view(s, List.of());
    }

    @Transactional
    public SettlementView cancel(Long id, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("作废结算单");
        Settlement s = load(id, cu.requireTenantId());
        if (s.isEverConfirmed()) {
            throw BusinessException.badRequest("已确认的结算单不能作废；如需修改，请申请修改并经对方同意");
        }
        if (s.getStatus() == SettlementStatus.CANCELLED) {
            throw BusinessException.badRequest("结算单已作废");
        }
        s.cancel();
        log(s, cu, "CANCEL", reason);
        return view(s, List.of());
    }

    // ---------- 已确认结算单的修改：须双方同意 ----------

    @Transactional
    public SettlementView requestAmendment(Long id, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("申请修改结算单");
        Long me = cu.requireTenantId();
        Settlement s = load(id, me);
        requireStatus(s, SettlementStatus.CONFIRMED, "只有已确认的结算单需要申请修改");
        s.requestAmendment(me, reason);
        log(s, cu, "REQUEST_AMENDMENT", reason);
        return view(s, List.of());
    }

    @Transactional
    public SettlementView approveAmendment(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("同意修改");
        Settlement s = requireCounterpartyOfAmendment(id, cu);
        s.approveAmendment();
        log(s, cu, "APPROVE_AMENDMENT", "结算单回到草稿，修改后需双方重新确认");
        return view(s, List.of());
    }

    @Transactional
    public SettlementView rejectAmendment(Long id, String reason) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("处理修改申请");
        Settlement s = requireCounterpartyOfAmendment(id, cu);
        s.closeAmendment();
        log(s, cu, "REJECT_AMENDMENT", reason);
        return view(s, List.of());
    }

    @Transactional
    public SettlementView withdrawAmendment(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("撤回修改申请");
        Long me = cu.requireTenantId();
        Settlement s = load(id, me);
        requireStatus(s, SettlementStatus.AMENDMENT_REQUESTED, "结算单没有待处理的修改申请");
        if (!me.equals(s.getAmendmentRequestedByTenantId())) {
            throw BusinessException.forbidden("只有申请方可以撤回修改申请");
        }
        s.closeAmendment();
        log(s, cu, "WITHDRAW_AMENDMENT", null);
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
        sb.append("磅单号,车牌号,过磅时间,净重(吨),计价依据,低位热值(大卡),含水率(%),结论,档位单价(元/吨),降价比例,结算单价(元/吨),金额(元),说明\n");
        DateTimeFormatter tf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        for (LineView l : v.lines()) {
            sb.append(csv(l.billNo())).append(',').append(csv(l.plateNo())).append(',')
                    .append(l.weighedAt().atZoneSameInstant(Zones.CN).format(tf)).append(',')
                    .append(l.netTon().toPlainString()).append(',').append(l.basisLabel()).append(',')
                    .append(l.lhvKcal() == null ? "" : l.lhvKcal()).append(',')
                    .append(str(l.moisturePct())).append(',').append(l.outcomeLabel()).append(',')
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

    // ---------- 计价 ----------

    /** 按磅单和检测报告给一条明细计价。r 为空或已驳回视为未抽检。 */
    private static void price(SettlementLine line, Weighbill w, InspectionReport r, Contract c, PricingRule rule) {
        if (r != null && r.getStatus() == ReportStatus.CONFIRMED) {
            PriceQuote q = PricingEngine.quote(rule, r.getLhvKcal(), r.getMoisturePct());
            line.price(w.getNetTon(), PricingBasis.SAMPLED, r.getId(), r.getLhvKcal(), r.getMoisturePct(), q);
            return;
        }
        BigDecimal unsampled = c.getUnsampledUnitPrice();
        PriceQuote q = unsampled != null
                ? new PriceQuote(PriceQuote.Outcome.PRICED, null, unsampled, null,
                        unsampled.setScale(2, RoundingMode.HALF_UP), "未抽检，视为合格，按合同约定的合格单价计价")
                : new PriceQuote(PriceQuote.Outcome.NEEDS_PRICE, null, null, null, null,
                        "未抽检，视为合格，但合同未约定合格单价，需人工填价");
        line.price(w.getNetTon(), PricingBasis.UNSAMPLED, null, null, null, q);
    }

    // ---------- 内部 ----------

    private Settlement load(Long id, Long me) {
        return settlements.findForTenant(id, me).orElseThrow(() -> BusinessException.notFound("结算单"));
    }

    private Settlement requireCounterpartyOfAmendment(Long id, CurrentUser cu) {
        Long me = cu.requireTenantId();
        Settlement s = load(id, me);
        requireStatus(s, SettlementStatus.AMENDMENT_REQUESTED, "结算单没有待处理的修改申请");
        if (me.equals(s.getAmendmentRequestedByTenantId())) {
            throw BusinessException.forbidden("修改申请需由合同对方处理");
        }
        return s;
    }

    private static SettlementLine findLine(Settlement s, Long lineId) {
        return s.getLines().stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> BusinessException.notFound("结算明细"));
    }

    private static void requireStatus(Settlement s, SettlementStatus expected, String message) {
        if (s.getStatus() != expected) {
            throw BusinessException.badRequest(message);
        }
    }

    private static boolean awaitingAction(Settlement s, Long me) {
        return switch (s.getStatus()) {
            case PENDING_CONFIRM -> !s.confirmedBy(me);
            case AMENDMENT_REQUESTED -> !me.equals(s.getAmendmentRequestedByTenantId());
            default -> false;
        };
    }

    private void log(Settlement s, CurrentUser cu, String action, String detail) {
        logs.save(new SettlementLog(s.getId(), cu.tenantId(), cu.userId(), action, detail));
    }

    private String billNo(SettlementLine line) {
        return weighbills.findById(line.getWeighbillId()).map(w -> "磅单 " + w.getBillNo()).orElse("磅单");
    }

    private Map<Long, Weighbill> weighbillsOf(Settlement s) {
        return weighbills.findByIdIn(s.getLines().stream().map(SettlementLine::getWeighbillId).toList()).stream()
                .collect(Collectors.toMap(Weighbill::getId, Function.identity()));
    }

    private Map<Long, InspectionReport> reportsOf(java.util.Collection<Weighbill> ws) {
        return reports.findAllById(ws.stream().map(Weighbill::getInspectionReportId).filter(Objects::nonNull)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(InspectionReport::getId, Function.identity()));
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
        Map<Long, Weighbill> ws = weighbillsOf(s);
        List<LineView> lineViews = s.getLines().stream().map(l -> {
            Weighbill w = ws.get(l.getWeighbillId());
            return new LineView(l.getId(), l.getWeighbillId(), w.getBillNo(), w.getPlateNo(), w.getWeighedAt(),
                    l.getNetTon(), l.getBasis(), l.getBasis().label(), l.getInspectionReportId(), l.getLhvKcal(),
                    l.getMoisturePct(), l.getOutcome(), SettlementDtos.outcomeLabel(l.getOutcome()),
                    l.getBasePrice(), l.getDiscountRate(), l.getUnitPrice(), l.getAmount(), l.isManualPrice(),
                    l.getNote());
        }).toList();
        List<SettlementLog> history = s.getId() == null ? List.of() : logs.findBySettlementIdOrderById(s.getId());
        Map<Long, String> userNames = users.findAllById(history.stream().map(SettlementLog::getUserId)
                .collect(Collectors.toSet())).stream().collect(Collectors.toMap(AppUser::getId, AppUser::getDisplayName));
        List<LogView> logViews = history.stream().map(h -> new LogView(h.getCreatedAt(), names.get(h.getTenantId()),
                userNames.get(h.getUserId()), h.getAction(), ACTION_LABELS.getOrDefault(h.getAction(), h.getAction()),
                h.getDetail())).toList();
        boolean canCancel = !s.isEverConfirmed() && s.getStatus() != SettlementStatus.CANCELLED;
        return new SettlementView(s.getId(), s.getSettlementNo(), c.getId(), c.getContractNo(), c.getType().label(),
                s.getSellerTenantId(), names.get(s.getSellerTenantId()), s.getBuyerTenantId(),
                names.get(s.getBuyerTenantId()), s.getPeriodStart(), s.getPeriodEnd(), s.getTotalNetTon(),
                s.getRejectedNetTon(), s.getTotalAmount(), s.getStatus(), s.getStatus().label(),
                s.getSellerConfirmedAt(), s.getBuyerConfirmedAt(), s.linesNeedingPrice(), s.getRemark(),
                s.isEverConfirmed(), s.getAmendmentCount(), s.getAmendmentRequestedByTenantId(),
                s.getAmendmentReason(), canCancel, s.getCreatedAt(), lineViews, skipped, logViews);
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
