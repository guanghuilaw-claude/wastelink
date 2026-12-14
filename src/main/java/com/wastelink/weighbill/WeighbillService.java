package com.wastelink.weighbill;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wastelink.common.BusinessException;
import com.wastelink.common.PageResult;
import com.wastelink.common.Zones;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.contract.ContractStatus;
import com.wastelink.contract.ContractType;
import com.wastelink.security.CurrentUser;
import com.wastelink.settlement.SettlementLine;
import com.wastelink.settlement.SettlementLineRepository;
import com.wastelink.tenant.TenantType;
import com.wastelink.weighbill.WeighbillDtos.ContractRef;
import com.wastelink.weighbill.WeighbillDtos.ImportError;
import com.wastelink.weighbill.WeighbillDtos.ImportResult;
import com.wastelink.weighbill.WeighbillDtos.LinkPurchaseRequest;
import com.wastelink.weighbill.WeighbillDtos.WeighbillRequest;
import com.wastelink.weighbill.WeighbillDtos.WeighbillView;

@Service
public class WeighbillService {

    /** CSV 表头（顺序固定）。 */
    public static final List<String> CSV_HEADER = List.of("磅单号", "车牌号", "司机", "毛重(吨)", "皮重(吨)", "过磅时间");
    private static final int MAX_IMPORT_ROWS = 5000;
    private static final List<DateTimeFormatter> TIME_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm"));

    private final WeighbillRepository weighbills;
    private final ContractRepository contracts;
    private final SettlementLineRepository settlementLines;

    public WeighbillService(WeighbillRepository weighbills, ContractRepository contracts,
                            SettlementLineRepository settlementLines) {
        this.weighbills = weighbills;
        this.contracts = contracts;
        this.settlementLines = settlementLines;
    }

    // ---------- 查询 ----------

    @Transactional(readOnly = true)
    public PageResult<WeighbillView> list(Long contractId, LocalDate from, LocalDate to, boolean withoutReport,
                                          int page, int size) {
        Long me = CurrentUser.get().requireTenantId();
        var result = weighbills.findVisible(me, contractId,
                from == null ? null : Zones.startOf(from),
                to == null ? null : Zones.startOf(to.plusDays(1)),
                withoutReport,
                PageRequest.of(page, Math.min(size, 200), Sort.by(Sort.Direction.DESC, "weighedAt", "id")));
        List<WeighbillView> views = views(result.getContent());
        return new PageResult<>(views, result.getTotalElements(), result.getNumber(), result.getSize());
    }

    // ---------- 焚烧厂录入 ----------

    @Transactional
    public WeighbillView create(WeighbillRequest req) {
        CurrentUser cu = requireIncinerator();
        if (weighbills.existsByTenantIdAndBillNo(cu.tenantId(), req.billNo().trim())) {
            throw BusinessException.conflict("磅单号 " + req.billNo() + " 已存在");
        }
        Contract c = requireSupplyContract(req.supplyContractId(), cu.tenantId());
        Weighbill w = new Weighbill(cu.tenantId(), cu.userId());
        apply(w, req, c);
        weighbills.save(w);
        return views(List.of(w)).get(0);
    }

    @Transactional
    public WeighbillView update(Long id, WeighbillRequest req) {
        CurrentUser cu = requireIncinerator();
        Weighbill w = weighbills.findByIdAndTenantId(id, cu.tenantId())
                .orElseThrow(() -> BusinessException.notFound("地磅单"));
        if (settlementLines.anyLocked(List.of(w.getId()))) {
            throw BusinessException.badRequest("地磅单所在结算单已提交或已确认，不能修改；如需修改请先申请修改结算单");
        }
        if (!w.getBillNo().equals(req.billNo().trim()) && weighbills.existsByTenantIdAndBillNo(cu.tenantId(), req.billNo().trim())) {
            throw BusinessException.conflict("磅单号 " + req.billNo() + " 已存在");
        }
        if (!w.getSupplyContractId().equals(req.supplyContractId())) {
            if (w.getInspectionReportId() != null) {
                throw BusinessException.badRequest("该地磅单已关联检测报告，不能改到其他合同");
            }
            w.setPurchaseContractId(null);
        }
        Contract c = requireSupplyContract(req.supplyContractId(), cu.tenantId());
        apply(w, req, c);
        return views(List.of(w)).get(0);
    }

    @Transactional
    public void delete(Long id) {
        CurrentUser cu = requireIncinerator();
        Weighbill w = weighbills.findByIdAndTenantId(id, cu.tenantId())
                .orElseThrow(() -> BusinessException.notFound("地磅单"));
        requireNotSettled(w);
        weighbills.delete(w);
    }

    /**
     * CSV 批量导入。整批校验，有任何一行出错则一行都不导入，返回逐行错误。
     * 编码自动识别 UTF-8（含 BOM）或 GBK（Excel 默认另存为的格式）。
     */
    @Transactional
    public ImportResult importCsv(Long supplyContractId, MultipartFile file) {
        CurrentUser cu = requireIncinerator();
        Contract c = requireSupplyContract(supplyContractId, cu.tenantId());
        List<String> lines = readLines(file);
        if (lines.isEmpty()) {
            throw BusinessException.badRequest("文件为空");
        }
        List<String> header = split(lines.get(0));
        if (header.size() < CSV_HEADER.size() || !header.subList(0, CSV_HEADER.size()).equals(CSV_HEADER)) {
            throw BusinessException.badRequest("表头应为：" + String.join(",", CSV_HEADER));
        }
        if (lines.size() - 1 > MAX_IMPORT_ROWS) {
            throw BusinessException.badRequest("单次最多导入 " + MAX_IMPORT_ROWS + " 行");
        }

        List<ImportError> errors = new ArrayList<>();
        List<Weighbill> parsed = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            int rowNo = i + 1;
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> cols = split(line);
            if (cols.size() < CSV_HEADER.size()) {
                errors.add(new ImportError(rowNo, "列数不足"));
                continue;
            }
            try {
                String billNo = required(cols.get(0), "磅单号");
                if (!seen.add(billNo)) {
                    throw new IllegalArgumentException("磅单号在文件中重复");
                }
                if (weighbills.existsByTenantIdAndBillNo(cu.tenantId(), billNo)) {
                    throw new IllegalArgumentException("磅单号已存在");
                }
                WeighbillRequest req = new WeighbillRequest(supplyContractId, billNo, required(cols.get(1), "车牌号"),
                        blankToNull(cols.get(2)), decimal(cols.get(3), "毛重"), decimal(cols.get(4), "皮重"),
                        time(cols.get(5)), null);
                Weighbill w = new Weighbill(cu.tenantId(), cu.userId());
                apply(w, req, c);
                parsed.add(w);
            } catch (IllegalArgumentException | BusinessException e) {
                errors.add(new ImportError(rowNo, e.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            return new ImportResult(0, errors);
        }
        weighbills.saveAll(parsed);
        return new ImportResult(parsed.size(), List.of());
    }

    // ---------- 供应链服务企业：标注货源的收购合同 ----------

    @Transactional
    public List<WeighbillView> linkPurchaseContract(LinkPurchaseRequest req) {
        CurrentUser cu = CurrentUser.get();
        Long me = cu.requireTenantId();
        cu.requireTenantType(TenantType.SERVICE_PROVIDER, "标注货源的收购合同");
        Contract purchase = null;
        if (req.purchaseContractId() != null) {
            purchase = contracts.findForTenant(req.purchaseContractId(), me)
                    .filter(c -> c.getType() == ContractType.PURCHASE && c.getBuyerTenantId().equals(me))
                    .orElseThrow(() -> BusinessException.notFound("收购合同"));
            if (purchase.getStatus() != ContractStatus.ACTIVE) {
                throw BusinessException.badRequest("收购合同未生效");
            }
        }
        List<Weighbill> list = weighbills.findByIdIn(req.weighbillIds());
        if (list.size() != req.weighbillIds().size()) {
            throw BusinessException.notFound("地磅单");
        }
        Map<Long, Contract> supply = contracts.findAllById(list.stream().map(Weighbill::getSupplyContractId)
                .collect(Collectors.toSet())).stream().collect(Collectors.toMap(Contract::getId, Function.identity()));
        for (Weighbill w : list) {
            if (!supply.get(w.getSupplyContractId()).getSellerTenantId().equals(me)) {
                throw BusinessException.forbidden("只能标注本企业供货的地磅单");
            }
            if (w.getPurchaseContractId() != null && !settlementLines
                    .findByContractIdAndWeighbillIdInAndActiveTrue(w.getPurchaseContractId(), List.of(w.getId()))
                    .isEmpty()) {
                throw BusinessException.badRequest("磅单 " + w.getBillNo() + " 已按原收购合同结算，不能更改");
            }
            if (purchase != null && !purchase.covers(Zones.dateOf(w.getWeighedAt()))) {
                throw BusinessException.badRequest("磅单 " + w.getBillNo() + " 的过磅日期不在收购合同期内");
            }
            w.setPurchaseContractId(purchase == null ? null : purchase.getId());
        }
        return views(list);
    }

    // ---------- 内部 ----------

    private static CurrentUser requireIncinerator() {
        CurrentUser cu = CurrentUser.get();
        cu.requireTenantType(TenantType.INCINERATOR, "录入地磅单");
        return cu;
    }

    private Contract requireSupplyContract(Long id, Long incineratorId) {
        Contract c = contracts.findForTenant(id, incineratorId)
                .filter(x -> x.getType() == ContractType.SUPPLY && x.getBuyerTenantId().equals(incineratorId))
                .orElseThrow(() -> BusinessException.notFound("供货合同"));
        if (c.getStatus() != ContractStatus.ACTIVE) {
            throw BusinessException.badRequest("供货合同未生效，不能录入地磅单");
        }
        return c;
    }

    private void requireNotSettled(Weighbill w) {
        if (settlementLines.existsByWeighbillIdAndActiveTrue(w.getId())) {
            throw BusinessException.badRequest("地磅单已进入结算单，不能删除；请先从结算单草稿中移除");
        }
    }

    private static void apply(Weighbill w, WeighbillRequest req, Contract c) {
        if (req.grossTon().compareTo(req.tareTon()) <= 0) {
            throw BusinessException.badRequest("毛重必须大于皮重");
        }
        if (!c.covers(Zones.dateOf(req.weighedAt()))) {
            throw BusinessException.badRequest("过磅日期不在合同期（" + c.getStartDate() + " 至 " + c.getEndDate() + "）内");
        }
        w.setSupplyContractId(c.getId());
        w.setBillNo(req.billNo().trim());
        w.setPlateNo(req.plateNo().trim());
        w.setDriverName(req.driverName());
        w.setWeights(req.grossTon(), req.tareTon());
        w.setWeighedAt(req.weighedAt());
        w.setRemark(req.remark());
    }

    private List<WeighbillView> views(List<Weighbill> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = list.stream().map(Weighbill::getId).collect(Collectors.toSet());
        Set<Long> settled = settlementLines.findByWeighbillIdInAndActiveTrue(ids).stream()
                .map(SettlementLine::getWeighbillId).collect(Collectors.toSet());
        Set<Long> contractIds = list.stream()
                .flatMap(w -> Stream.of(w.getSupplyContractId(), w.getPurchaseContractId()))
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> nos = contracts.findAllById(contractIds).stream()
                .collect(Collectors.toMap(Contract::getId, Contract::getContractNo));
        return list.stream().map(w -> new WeighbillView(w.getId(), w.getBillNo(), w.getPlateNo(), w.getDriverName(),
                w.getGrossTon(), w.getTareTon(), w.getNetTon(), w.getWeighedAt(),
                new ContractRef(w.getSupplyContractId(), nos.get(w.getSupplyContractId())),
                w.getPurchaseContractId() == null ? null
                        : new ContractRef(w.getPurchaseContractId(), nos.get(w.getPurchaseContractId())),
                w.getInspectionReportId(), settled.contains(w.getId()), w.getRemark())).toList();
    }

    private static List<String> readLines(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BusinessException.badRequest("请上传 CSV 文件");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, Charset.forName("GBK"));
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        return text.lines().toList();
    }

    private static List<String> split(String line) {
        return Stream.of(line.split(",", -1)).map(s -> s.trim().replaceAll("^\"|\"$", "")).toList();
    }

    private static String required(String v, String name) {
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException(name + "为空");
        }
        return v.trim();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static BigDecimal decimal(String v, String name) {
        try {
            BigDecimal d = new BigDecimal(required(v, name));
            if (d.signum() < 0 || d.scale() > 3) {
                throw new IllegalArgumentException(name + "须为非负数，最多 3 位小数");
            }
            return d;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + "不是有效数字");
        }
    }

    private static OffsetDateTime time(String v) {
        String s = required(v, "过磅时间");
        for (DateTimeFormatter f : TIME_FORMATS) {
            try {
                return LocalDateTime.parse(s, f).atZone(Zones.CN).toOffsetDateTime();
            } catch (DateTimeParseException ignored) {
                // 尝试下一种格式
            }
        }
        throw new IllegalArgumentException("过磅时间格式应为 2027-01-15 08:30");
    }
}
