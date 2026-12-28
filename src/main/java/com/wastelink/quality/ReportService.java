package com.wastelink.quality;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.security.SecurityUtils;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.settlement.UnsampledSettlements;
import com.wastelink.weighbridge.WeighbridgeTicket;
import com.wastelink.weighbridge.WeighbridgeTicketRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class ReportService {
    private final QualityReportRepository reports;
    private final ContractRepository contracts;
    private final WeighbridgeTicketRepository tickets;
    private final ReportFileStorage storage;
    private final JdbcTemplate jdbc;

    private final ContractAccess access;
    private final UnsampledSettlements unsampled;

    public ReportService(QualityReportRepository reports, ContractRepository contracts,
                         WeighbridgeTicketRepository tickets, ReportFileStorage storage, JdbcTemplate jdbc,
            ContractAccess access, UnsampledSettlements unsampled) {
        this.access = access;
        this.unsampled = unsampled;
        this.reports = reports;
        this.contracts = contracts;
        this.tickets = tickets;
        this.storage = storage;
        this.jdbc = jdbc;
    }

    /**
     * 上传检测报告（供货合同双方均可）。焚烧厂主管或负责人上传的直接视为已确认；
     * 焚烧厂操作员和对方上传的需主管或负责人确认。
     */
    @Transactional
    public ReportDtos.ReportView upload(Long myTenantId, ReportDtos.ReportRequest req, MultipartFile file) {
        Contract c = contracts.findById(req.contractId())
                .filter(x -> x.getType() == Contract.Type.SUPPLY && access.canSee(x))
                .orElseThrow(() -> BizException.notFound("供货合同"));
        String no = req.reportNo().trim();
        if (reports.existsByContractIdAndReportNo(c.getId(), no)) {
            throw BizException.conflict("该合同下报告编号 " + no + " 已存在");
        }
        QualityReport r = new QualityReport();
        r.setReportNo(no);
        r.setContractId(c.getId());
        r.setUploadedByTenantId(myTenantId);
        r.setLabName(req.labName().trim());
        r.setSampledOn(req.sampledOn());
        r.setReportedOn(req.reportedOn());
        r.setCalorificValue(req.calorificValue());
        r.setMoisture(req.moisture());
        r.setRemark(req.remark());
        boolean approver = canApprove(c, myTenantId);
        r.setStatus(approver ? QualityReport.Status.CONFIRMED : QualityReport.Status.PENDING);
        r.setConfirmedAt(approver ? Instant.now() : null);
        if (file != null && !file.isEmpty()) {
            r.setFilePath(storage.save(file));
            r.setFileName(file.getOriginalFilename());
        }
        reports.save(r);
        if (req.ticketIds() != null && !req.ticketIds().isEmpty()) {
            link(r, req.ticketIds(), approver);
        }
        return view(r);
    }

    /** 焚烧厂主管或负责人确认、退回 */
    @Transactional
    public ReportDtos.ReportView review(Long id, Long myTenantId, ReportDtos.ReviewRequest req) {
        QualityReport r = loadForUpdate(id, myTenantId);
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        if (!myTenantId.equals(c.getBuyerTenantId())) {
            throw BizException.forbidden("检测报告由焚烧厂确认");
        }
        if (!canApprove(c, myTenantId)) {
            throw BizException.forbidden("检测报告须由焚烧厂的主管或负责人确认");
        }
        if (!req.approve()) {
            ensureNotUsed(r);
        } else if (req.revision() == null || req.revision() != r.getRevision()) {
            throw BizException.conflict("这份报告关联的磅单已有变化，请刷新核对后再确认");
        }
        r.setStatus(req.approve() ? QualityReport.Status.CONFIRMED : QualityReport.Status.REJECTED);
        r.setConfirmedAt(req.approve() ? Instant.now() : null);
        if (req.remark() != null) {
            r.setRemark(req.remark());
        }
        return view(r);
    }

    /** 增加关联的地磅单 */
    @Transactional
    public ReportDtos.ReportView linkTickets(Long id, Long myTenantId, Set<Long> ticketIds) {
        QualityReport r = loadForUpdate(id, myTenantId);
        // 经收购合同能看到报告的一方只能看，不能改供货合同的磅单
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        if (!access.canSee(c)) {
            throw BizException.forbidden("只有供货合同双方可以为检测报告关联地磅单");
        }
        link(r, ticketIds, canApprove(c, myTenantId));
        return view(r);
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.ReportView> listByContract(Long contractId, Long myTenantId) {
        contracts.findById(contractId).filter(access::canSee)
                .orElseThrow(() -> BizException.notFound("合同"));
        return reports.findByContractIdOrderByReportedOnDescIdDesc(contractId).stream().map(this::view).toList();
    }

    /** 等当前账号确认的检测报告；不能确认的账号（非焚烧厂主管、负责人）得到空列表 */
    @Transactional(readOnly = true)
    public List<ReportDtos.PendingView> awaitingMyReview(Long myTenantId) {
        var scope = access.scope();
        List<QualityReport> pending = reports.findForBuyer(myTenantId, QualityReport.Status.PENDING);
        Map<Long, Contract> cs = contracts.findAllById(pending.stream().map(QualityReport::getContractId).toList())
                .stream().collect(Collectors.toMap(Contract::getId, Function.identity()));
        return pending.stream()
                .filter(r -> scope.allows(r.getContractId()) && canApprove(cs.get(r.getContractId()), myTenantId))
                .map(r -> new ReportDtos.PendingView(r.getId(), r.getContractId(), cs.get(r.getContractId()).getName(),
                        r.getReportNo(), r.getLabName(), r.getCalorificValue(), r.getMoisture(), r.getReportedOn(),
                        tickets.findByQualityReportId(r.getId()).size()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ReportDtos.ReportView get(Long id, Long myTenantId) {
        return view(loadVisible(id, myTenantId));
    }

    public record FileRef(Path path, String fileName) {
    }

    @Transactional(readOnly = true)
    public FileRef file(Long id, Long myTenantId) {
        QualityReport r = loadVisible(id, myTenantId);
        if (r.getFilePath() == null) {
            throw BizException.notFound("报告文件");
        }
        return new FileRef(storage.resolve(r.getFilePath()), r.getFileName());
    }

    /** 确认结果直接决定结算单价，只有焚烧厂的主管和负责人有这个权限 */
    private static boolean canApprove(Contract c, Long myTenantId) {
        UserRole role = SecurityUtils.current().role();
        return myTenantId.equals(c.getBuyerTenantId()) && (role == UserRole.OWNER || role == UserRole.SUPERVISOR);
    }

    private void link(QualityReport r, Set<Long> ticketIds, boolean approver) {
        List<WeighbridgeTicket> ts = tickets.findAllById(ticketIds);
        if (ts.size() != ticketIds.size()) {
            throw BizException.notFound("部分地磅单");
        }
        boolean added = false;
        for (WeighbridgeTicket t : ts) {
            if (!t.getContractId().equals(r.getContractId())) {
                throw BizException.badRequest("地磅单 " + t.getTicketNo() + " 不属于该报告的合同");
            }
            if (r.getId().equals(t.getQualityReportId())) {
                continue;
            }
            // 焚烧厂确认的是当时看到的那些车次，之后要加车次等于再确认一次
            if (r.getStatus() == QualityReport.Status.CONFIRMED && !approver) {
                throw BizException.badRequest("报告 " + r.getReportNo() + " 已由焚烧厂确认，新的地磅单只能由焚烧厂的主管或负责人关联");
            }
            if (t.getQualityReportId() != null) {
                Integer n = jdbc.queryForObject("SELECT count(*) FROM settlement_item WHERE ticket_id = ? AND active",
                        Integer.class, t.getId());
                if (n != null && n > 0) {
                    throw BizException.badRequest("地磅单 " + t.getTicketNo() + " 已结算，不能更换检测报告");
                }
                // 已确认的报告只有焚烧厂主管或负责人能换，且只能换成另一份已确认的
                QualityReport old = reports.findForUpdate(t.getQualityReportId()).orElseThrow();
                if (old.getStatus() == QualityReport.Status.CONFIRMED
                        && !(approver && r.getStatus() == QualityReport.Status.CONFIRMED)) {
                    throw BizException.badRequest("地磅单 " + t.getTicketNo() + " 已有焚烧厂确认的检测报告 "
                            + old.getReportNo() + "，不能替换；如原报告有误，请由焚烧厂主管或负责人上传正确的报告");
                }
                // 原报告少了一车，停在旧页面上的确认同样作废
                old.setRevision(old.getRevision() + 1);
            }
            t.setQualityReportId(r.getId());
            added = true;
        }
        if (added) {
            r.setRevision(r.getRevision() + 1);
        }
    }

    /**
     * 可见：供货合同双方；以及买卖链上各层收购合同的双方（上游按它结算，需要看到检测依据）。
     */
    private QualityReport loadVisible(Long id, Long myTenantId) {
        return visible(reports.findById(id), myTenantId);
    }

    private QualityReport loadForUpdate(Long id, Long myTenantId) {
        return visible(reports.findForUpdate(id), myTenantId);
    }

    private QualityReport visible(Optional<QualityReport> found, Long myTenantId) {
        QualityReport r = found.orElseThrow(() -> BizException.notFound("检测报告"));
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        var scope = access.scope();
        if (c.isParty(myTenantId) && scope.allows(c.getId())) {
            return r;
        }
        if (ticketsViaChain(r.getId()).isEmpty()) {
            throw BizException.notFound("检测报告");
        }
        return r;
    }

    /** 报告关联的磅单里，当前账号经自己那层收购合同能看到的 */
    private Set<Long> ticketsViaChain(Long reportId) {
        var scope = access.scope();
        Set<Long> ids = new HashSet<>();
        jdbc.query("""
                SELECT l.ticket_id, l.contract_id FROM ticket_link l JOIN weighbridge_ticket t ON t.id = l.ticket_id
                WHERE t.quality_report_id = ? AND (l.seller_tenant_id = ? OR l.buyer_tenant_id = ?)
                """, rs -> {
            if (scope.allows(rs.getLong(2))) {
                ids.add(rs.getLong(1));
            }
        }, reportId, scope.tenantId(), scope.tenantId());
        return ids;
    }

    private void ensureNotUsed(QualityReport r) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM settlement_item si JOIN weighbridge_ticket t ON t.id = si.ticket_id
                WHERE t.quality_report_id = ? AND si.active
                """, Integer.class, r.getId());
        if (n != null && n > 0) {
            throw BizException.badRequest("该报告已用于结算，不能退回；请先作废相关结算单");
        }
    }

    private ReportDtos.ReportView view(QualityReport r) {
        List<WeighbridgeTicket> linked = tickets.findByQualityReportId(r.getId());
        // 上游企业只看得到自己那几车，也不给供货合同和上传方
        boolean direct = access.canSee(contracts.findById(r.getContractId()).orElseThrow());
        if (!direct) {
            Set<Long> mine = ticketsViaChain(r.getId());
            linked = linked.stream().filter(t -> mine.contains(t.getId())).toList();
        }
        List<String> nos = linked.stream().map(WeighbridgeTicket::getTicketNo).toList();
        var settledBy = unsampled.byTicket(linked.stream().map(WeighbridgeTicket::getId).toList());
        List<ReportDtos.SettledTicket> settled = linked.stream()
                .flatMap(t -> settledBy.getOrDefault(t.getId(), List.of()).stream()
                        .map(no -> new ReportDtos.SettledTicket(t.getTicketNo(), no)))
                .toList();
        return new ReportDtos.ReportView(r.getId(), r.getReportNo(),
                direct ? r.getContractId() : null, direct ? r.getUploadedByTenantId() : null,
                r.getLabName(), r.getSampledOn(), r.getReportedOn(), r.getCalorificValue(), r.getMoisture(),
                r.getFileName(), r.getFilePath() != null, r.getStatus(), r.getStatus().label(), r.getConfirmedAt(),
                r.getRemark(), nos, r.getRevision(), r.getCreatedAt(), settled);
    }
}
