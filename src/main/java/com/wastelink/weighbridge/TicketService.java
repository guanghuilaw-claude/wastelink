package com.wastelink.weighbridge;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.BizException;
import com.wastelink.contract.Contract;
import com.wastelink.contract.ContractRepository;
import com.wastelink.fleet.Driver;
import com.wastelink.fleet.DriverRepository;
import com.wastelink.fleet.FleetDtos;
import com.wastelink.fleet.Vehicle;
import com.wastelink.fleet.VehicleRepository;
import com.wastelink.quality.QualityReport;
import com.wastelink.settlement.UnsampledSettlements;
import com.wastelink.quality.QualityReportRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class TicketService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final WeighbridgeTicketRepository tickets;
    private final ContractRepository contracts;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final QualityReportRepository reports;
    private final JdbcTemplate jdbc;

    private final ContractAccess access;
    private final UnsampledSettlements unsampled;
    private final TicketLinkRepository links;
    private final TicketChain chain;

    public TicketService(WeighbridgeTicketRepository tickets, ContractRepository contracts, VehicleRepository vehicles,
                         DriverRepository drivers, QualityReportRepository reports, JdbcTemplate jdbc,
            ContractAccess access, UnsampledSettlements unsampled, TicketLinkRepository links, TicketChain chain) {
        this.links = links;
        this.chain = chain;
        this.access = access;
        this.unsampled = unsampled;
        this.tickets = tickets;
        this.contracts = contracts;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.reports = reports;
        this.jdbc = jdbc;
    }

    /** 焚烧厂录入地磅单 */
    @Transactional
    public TicketDtos.TicketView create(Long myTenantId, TicketDtos.TicketRequest req) {
        String no = req.ticketNo().trim();
        if (tickets.existsByIncineratorTenantIdAndTicketNo(myTenantId, no)) {
            throw BizException.conflict("磅单号 " + no + " 已存在");
        }
        WeighbridgeTicket t = new WeighbridgeTicket();
        t.setIncineratorTenantId(myTenantId);
        Contract supply = loadSupplyContractAsBuyer(req.contractId(), myTenantId);
        fill(t, req, supply);
        tickets.save(t);
        chain.applyDefaults(t, supply);
        return view(t);
    }

    @Transactional
    public TicketDtos.TicketView update(Long id, Long myTenantId, TicketDtos.TicketRequest req) {
        WeighbridgeTicket t = loadOwned(id, myTenantId);
        ensureNotSettled(t);
        String no = req.ticketNo().trim();
        if (!no.equals(t.getTicketNo()) && tickets.existsByIncineratorTenantIdAndTicketNo(myTenantId, no)) {
            throw BizException.conflict("磅单号 " + no + " 已存在");
        }
        boolean contractChanged = !req.contractId().equals(t.getContractId());
        boolean dayChanged = !req.weighedAt().toLocalDate().equals(t.getWeighedAt().atZone(ZONE).toLocalDate());
        if (contractChanged) {
            t.setQualityReportId(null);
        }
        Contract supply = loadSupplyContractAsBuyer(req.contractId(), myTenantId);
        fill(t, req, supply);
        if (contractChanged || dayChanged) {
            chain.afterEdit(t, supply, contractChanged);
        }
        return view(t);
    }

    @Transactional
    public void delete(Long id, Long myTenantId) {
        WeighbridgeTicket t = loadOwned(id, myTenantId);
        ensureNotSettled(t);
        tickets.delete(t);
    }

    /**
     * 供应链服务企业把自己卖出的这一车关联到买料的收购合同（上游 → 本企业），用于和上游结算。
     * 传 null 表示取消关联。
     */
    @Transactional
    public TicketDtos.TicketView setSourceContract(Long id, Long myTenantId, Long sourceContractId) {
        WeighbridgeTicket t = tickets.findForUpdate(id).orElseThrow(() -> BizException.notFound("地磅单"));
        chain.setUpstream(t, myTenantId, sourceContractId);
        links.flush();
        return view(t);
    }

    @Transactional(readOnly = true)
    public TicketDtos.TicketPage search(Long myTenantId, Long contractId, Instant from, Instant to,
                                                    String plate, Boolean hasReport, int page, int size) {
        var scope = access.scope();
        Page<WeighbridgeTicket> p = tickets.searchVisible(myTenantId, scope.all(), scope.idsForQuery(), contractId, from, to, plate, hasReport,
                PageRequest.of(page, Math.min(size, 200)));
        // 合计按全部查询结果算，不能只加当前这一页
        BigDecimal netWeight = tickets.sumVisible(myTenantId, scope.all(), scope.idsForQuery(), contractId, from, to,
                plate, hasReport);
        return new TicketDtos.TicketPage(views(p.getContent()),
                p.getTotalElements(), p.getNumber(), p.getSize(), netWeight);
    }

    Contract loadSupplyContractAsBuyer(Long contractId, Long myTenantId) {
        Contract c = contracts.findById(contractId)
                .filter(x -> x.getType() == Contract.Type.SUPPLY && myTenantId.equals(x.getBuyerTenantId())
                        && access.canSee(x))
                .orElseThrow(() -> BizException.notFound("供货合同"));
        if (c.getStatus() != Contract.Status.ACTIVE) {
            throw BizException.badRequest("合同 " + c.getContractNo() + " 未生效，不能录入地磅单");
        }
        return c;
    }

    void fill(WeighbridgeTicket t, TicketDtos.TicketRequest req, Contract c) {
        if (req.tareWeight().compareTo(req.grossWeight()) > 0) {
            throw BizException.badRequest("皮重不能大于毛重");
        }
        if (!c.coversDate(req.weighedAt().toLocalDate())) {
            throw BizException.badRequest("过磅日期 " + req.weighedAt().toLocalDate() + " 不在合同有效期（"
                    + c.getStartDate() + " 至 " + c.getEndDate() + "）内");
        }
        BigDecimal gross = req.grossWeight().setScale(3, RoundingMode.HALF_UP);
        BigDecimal tare = req.tareWeight().setScale(3, RoundingMode.HALF_UP);
        String plate = FleetDtos.normalizePlate(req.plateNo());
        t.setTicketNo(req.ticketNo().trim());
        t.setContractId(c.getId());
        t.setPlateNo(plate);
        t.setDriverName(req.driverName() == null ? null : req.driverName().trim());
        t.setGrossWeight(gross);
        t.setTareWeight(tare);
        t.setNetWeight(gross.subtract(tare));
        t.setWeighedAt(toInstant(req.weighedAt()));
        t.setRemark(req.remark());
        // 按车牌、姓名匹配合同下登记的车辆和司机（匹配不上不影响录入）
        t.setVehicleId(vehicles.findByIdIn(c.getVehicleIds()).stream()
                .filter(v -> v.getPlateNo().equals(plate)).map(Vehicle::getId).findFirst().orElse(null));
        t.setDriverId(t.getDriverName() == null ? null : drivers.findByIdIn(c.getDriverIds()).stream()
                .filter(d -> d.getName().equals(t.getDriverName())).map(Driver::getId).findFirst().orElse(null));
    }

    public static Instant toInstant(LocalDateTime ldt) {
        return ldt.atZone(ZONE).toInstant();
    }

    private WeighbridgeTicket loadOwned(Long id, Long myTenantId) {
        return tickets.findForUpdate(id).filter(t -> myTenantId.equals(t.getIncineratorTenantId())
                        && access.scope().allows(t.getContractId()))
                .orElseThrow(() -> BizException.notFound("地磅单"));
    }

    /** 已进入有效结算单的地磅单不能修改或删除。 */
    public void ensureNotSettled(WeighbridgeTicket t) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM settlement_item WHERE ticket_id = ? AND active", Integer.class, t.getId());
        if (n != null && n > 0) {
            throw BizException.badRequest("地磅单 " + t.getTicketNo() + " 已进入结算单，如需修改请先作废结算单");
        }
    }

    private TicketDtos.TicketView view(WeighbridgeTicket t) {
        return views(List.of(t)).get(0);
    }

    /** 按当前账号的视角输出：每家只看到自己这一层的合同 */
    private List<TicketDtos.TicketView> views(List<WeighbridgeTicket> ts) {
        var scope = access.scope();
        Long me = scope.tenantId();
        List<Long> ids = ts.stream().map(WeighbridgeTicket::getId).toList();
        Map<Long, Long> saleOf = new HashMap<>();
        Map<Long, Long> sourceOf = new HashMap<>();
        for (TicketLink l : links.findByTicketIdIn(ids)) {
            if (me.equals(l.getSellerTenantId())) {
                saleOf.put(l.getTicketId(), l.getContractId());
            } else if (me.equals(l.getBuyerTenantId())) {
                sourceOf.put(l.getTicketId(), l.getContractId());
            }
        }
        Set<Long> cids = new HashSet<>(saleOf.values());
        cids.addAll(sourceOf.values());
        ts.forEach(t -> cids.add(t.getContractId()));
        Map<Long, Contract> cs = contracts.findAllById(cids).stream()
                .collect(Collectors.toMap(Contract::getId, Function.identity()));
        Map<Long, QualityReport> rs = reports.findAllById(ts.stream().map(WeighbridgeTicket::getQualityReportId)
                        .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(QualityReport::getId, Function.identity()));
        Map<Long, List<String>> settled = unsampled.byTicket(ids);
        return ts.stream().map(t -> {
            Contract sale = cs.get(cs.get(t.getContractId()).isParty(me) ? t.getContractId() : saleOf.get(t.getId()));
            if (sale != null && !scope.allows(sale.getId())) {
                sale = null;
            }
            Long sourceId = sourceOf.get(t.getId());
            QualityReport r = rs.get(t.getQualityReportId());
            return new TicketDtos.TicketView(t.getId(), t.getTicketNo(),
                    sale == null ? null : sale.getId(), sale == null ? null : sale.getContractNo(),
                    sourceId, sourceId == null || !scope.allows(sourceId) ? null : cs.get(sourceId).getContractNo(),
                    t.getPlateNo(), t.getDriverName(), t.getVehicleId(), t.getDriverId(),
                    t.getGrossWeight(), t.getTareWeight(), t.getNetWeight(), t.getWeighedAt(), t.getQualityReportId(),
                    r == null ? null : r.getCalorificValue(), r == null ? null : r.getMoisture(),
                    r == null ? null : r.getStatus().label(), t.getRemark(),
                    settled.getOrDefault(t.getId(), List.of()));
        }).toList();
    }
}
