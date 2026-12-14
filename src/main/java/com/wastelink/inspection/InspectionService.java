package com.wastelink.inspection;

import java.util.Collection;
import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wastelink.common.BusinessException;
import com.wastelink.common.FileStorage;
import com.wastelink.common.PageResult;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.contract.ContractStatus;
import com.wastelink.contract.ContractType;
import com.wastelink.inspection.InspectionDtos.LinkedWeighbill;
import com.wastelink.inspection.InspectionDtos.ReportMeta;
import com.wastelink.inspection.InspectionDtos.ReportView;
import com.wastelink.security.CurrentUser;
import com.wastelink.settlement.SettlementLineRepository;
import com.wastelink.weighbill.Weighbill;
import com.wastelink.weighbill.WeighbillRepository;

/**
 * 第三方检测报告。供货合同任一方上传，焚烧厂（主管/负责人）确认后才能用于结算。
 * 一份报告可关联同一供货合同下的多张地磅单（一个批次）。
 */
@Service
public class InspectionService {

    private final InspectionReportRepository reports;
    private final ContractRepository contracts;
    private final WeighbillRepository weighbills;
    private final SettlementLineRepository settlementLines;
    private final FileStorage storage;

    public InspectionService(InspectionReportRepository reports, ContractRepository contracts,
                             WeighbillRepository weighbills, SettlementLineRepository settlementLines,
                             FileStorage storage) {
        this.reports = reports;
        this.contracts = contracts;
        this.weighbills = weighbills;
        this.settlementLines = settlementLines;
        this.storage = storage;
    }

    @Transactional(readOnly = true)
    public PageResult<ReportView> list(Long contractId, ReportStatus status, int page, int size) {
        Long me = CurrentUser.get().requireTenantId();
        return PageResult.of(reports.findVisible(me, contractId, status,
                PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "id"))), r -> view(r, me));
    }

    @Transactional(readOnly = true)
    public ReportView get(Long id) {
        Long me = CurrentUser.get().requireTenantId();
        return view(load(id, me), me);
    }

    @Transactional
    public ReportView upload(ReportMeta meta, MultipartFile file) {
        CurrentUser cu = CurrentUser.get();
        Long me = cu.requireTenantId();
        Contract c = contracts.findForTenant(meta.contractId(), me)
                .filter(x -> x.getType() == ContractType.SUPPLY)
                .orElseThrow(() -> BusinessException.notFound("供货合同"));
        if (c.getStatus() != ContractStatus.ACTIVE && c.getStatus() != ContractStatus.TERMINATED) {
            throw BusinessException.badRequest("合同未生效，不能上传检测报告");
        }
        if (reports.existsByContractIdAndReportNo(c.getId(), meta.reportNo().trim())) {
            throw BusinessException.conflict("该合同下已有编号为 " + meta.reportNo() + " 的检测报告");
        }
        FileStorage.Stored stored = storage.store(file);
        InspectionReport r = new InspectionReport(c.getId(), me, cu.userId());
        r.setReportNo(meta.reportNo().trim());
        r.setAgency(meta.agency().trim());
        r.setSampledAt(meta.sampledAt());
        r.setLhvKcal(meta.lhvKcal());
        r.setMoisturePct(meta.moisturePct());
        r.setFile(stored.originalName(), stored.relativePath(), stored.contentType());
        reports.save(r);
        if (meta.weighbillIds() != null && !meta.weighbillIds().isEmpty()) {
            attach(r, meta.weighbillIds());
        }
        return view(r, me);
    }

    @Transactional
    public ReportView linkWeighbills(Long id, Collection<Long> weighbillIds) {
        CurrentUser cu = CurrentUser.get();
        Long me = cu.requireTenantId();
        InspectionReport r = load(id, me);
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        boolean isPlant = c.getBuyerTenantId().equals(me);
        boolean isUploaderWhilePending = r.getUploadedByTenantId().equals(me) && r.getStatus() == ReportStatus.PENDING;
        if (!isPlant && !isUploaderWhilePending) {
            throw BusinessException.forbidden("只有焚烧厂或上传方（确认前）可以关联地磅单");
        }
        if (r.getStatus() == ReportStatus.REJECTED) {
            throw BusinessException.badRequest("报告已驳回，不能关联地磅单");
        }
        attach(r, weighbillIds);
        return view(r, me);
    }

    @Transactional
    public ReportView confirm(Long id) {
        CurrentUser cu = CurrentUser.get();
        InspectionReport r = requirePlantManager(id, cu, "确认检测报告");
        if (r.getStatus() != ReportStatus.PENDING) {
            throw BusinessException.badRequest("报告" + r.getStatus().label() + "，不能再确认");
        }
        r.confirm(cu.userId());
        return view(r, cu.tenantId());
    }

    @Transactional
    public ReportView reject(Long id, String reason) {
        CurrentUser cu = CurrentUser.get();
        InspectionReport r = requirePlantManager(id, cu, "驳回检测报告");
        if (r.getStatus() != ReportStatus.PENDING) {
            throw BusinessException.badRequest("报告" + r.getStatus().label() + "，不能驳回");
        }
        r.reject(cu.userId(), reason);
        // 释放关联的地磅单，便于重新上传报告
        weighbills.findByInspectionReportId(r.getId()).forEach(w -> w.setInspectionReportId(null));
        return view(r, cu.tenantId());
    }

    public record FileDownload(Resource resource, String fileName, String contentType) {
    }

    @Transactional(readOnly = true)
    public FileDownload file(Long id) {
        InspectionReport r = load(id, CurrentUser.get().requireTenantId());
        if (r.getFilePath() == null) {
            throw BusinessException.notFound("报告文件");
        }
        return new FileDownload(storage.load(r.getFilePath()), r.getFileName(), r.getFileContentType());
    }

    // ---------- 内部 ----------

    private void attach(InspectionReport r, Collection<Long> ids) {
        List<Weighbill> list = weighbills.findByIdIn(ids);
        if (list.size() != ids.size()) {
            throw BusinessException.notFound("地磅单");
        }
        for (Weighbill w : list) {
            if (!w.getSupplyContractId().equals(r.getContractId())) {
                throw BusinessException.badRequest("磅单 " + w.getBillNo() + " 不属于该报告的供货合同");
            }
            if (w.getInspectionReportId() != null && !w.getInspectionReportId().equals(r.getId())) {
                throw BusinessException.badRequest("磅单 " + w.getBillNo() + " 已关联其他检测报告");
            }
        }
        if (settlementLines.existsByWeighbillIdInAndActiveTrue(ids)) {
            throw BusinessException.badRequest("所选地磅单中有已进入结算单的，不能再关联检测报告");
        }
        list.forEach(w -> w.setInspectionReportId(r.getId()));
    }

    private InspectionReport load(Long id, Long me) {
        return reports.findVisible(id, me).orElseThrow(() -> BusinessException.notFound("检测报告"));
    }

    private InspectionReport requirePlantManager(Long id, CurrentUser cu, String action) {
        Long me = cu.requireTenantId();
        InspectionReport r = load(id, me);
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        if (!c.getBuyerTenantId().equals(me)) {
            throw BusinessException.forbidden("只有焚烧厂可以" + action);
        }
        cu.requireManager(action);
        return r;
    }

    private ReportView view(InspectionReport r, Long me) {
        Contract c = contracts.findById(r.getContractId()).orElseThrow();
        List<LinkedWeighbill> ws = weighbills.findByInspectionReportId(r.getId()).stream()
                .map(w -> new LinkedWeighbill(w.getId(), w.getBillNo(), w.getPlateNo(), w.getNetTon(), w.getWeighedAt()))
                .toList();
        boolean canConfirm = r.getStatus() == ReportStatus.PENDING && c.getBuyerTenantId().equals(me)
                && CurrentUser.get().isManager();
        return new ReportView(r.getId(), c.getId(), c.getContractNo(), r.getReportNo(), r.getAgency(),
                r.getSampledAt(), r.getLhvKcal(), r.getMoisturePct(), r.getFileName(), r.getFilePath() != null,
                r.getUploadedByTenantId(), r.getStatus(), r.getStatus().label(), r.getRejectReason(),
                r.getConfirmedAt(), r.getCreatedAt(), ws, canConfirm);
    }
}
