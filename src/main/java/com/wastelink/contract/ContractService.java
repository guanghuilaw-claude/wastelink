package com.wastelink.contract;

import com.wastelink.access.ContractAccess;
import com.wastelink.common.UserRole;
import com.wastelink.user.AppUser;
import com.wastelink.user.AppUserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import com.wastelink.common.BizException;
import com.wastelink.common.NoGenerator;
import com.wastelink.common.PageResult;
import com.wastelink.common.TenantType;
import com.wastelink.fleet.Driver;
import com.wastelink.fleet.DriverRepository;
import com.wastelink.fleet.Vehicle;
import com.wastelink.fleet.VehicleRepository;
import com.wastelink.pricing.PriceTemplate;
import com.wastelink.pricing.PriceTemplateRepository;
import com.wastelink.pricing.PriceTier;
import com.wastelink.pricing.PricingRules;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ContractService {
    private final ContractRepository contracts;
    private final TenantRepository tenants;
    private final PriceTemplateRepository templates;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;

    private final ContractAccess access;
    private final AppUserRepository users;
    private final JdbcTemplate jdbc;

    public ContractService(ContractRepository contracts, TenantRepository tenants, PriceTemplateRepository templates,
                           VehicleRepository vehicles, DriverRepository drivers,
            ContractAccess access,
            AppUserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
        this.access = access;
        this.contracts = contracts;
        this.tenants = tenants;
        this.templates = templates;
        this.vehicles = vehicles;
        this.drivers = drivers;
    }

    /** 读取当前企业可见的合同（本企业是合同一方），否则视为不存在。 */
    @Transactional(readOnly = true)
    public Contract loadVisible(Long id, Long tenantId) {
        return contracts.findById(id).filter(c -> c.isParty(tenantId) && access.scope().allows(c.getId()))
                .orElseThrow(() -> BizException.notFound("合同"));
    }

    /** 要改合同时用：先锁行再读，避免并发的修改、确认互相覆盖。 */
    private Contract loadForUpdate(Long id, Long tenantId) {
        return contracts.findForUpdate(id).filter(c -> c.isParty(tenantId) && access.scope().allows(c.getId()))
                .orElseThrow(() -> BizException.notFound("合同"));
    }

    @Transactional
    public ContractDtos.ContractView create(Long myTenantId, ContractDtos.CreateRequest req) {
        if (myTenantId.equals(req.counterpartyTenantId())) {
            throw BizException.badRequest("不能和本企业签合同");
        }
        Tenant me = tenants.findById(myTenantId).orElseThrow();
        Tenant other = tenants.findById(req.counterpartyTenantId())
                .filter(t -> t.getStatus() == Tenant.Status.ACTIVE)
                .orElseThrow(() -> BizException.notFound("合同对方企业"));
        checkDates(req.startDate(), req.endDate());

        Contract c = new Contract();
        Contract.Type type = resolveParties(c, me, other, req.mySide());
        c.setType(type);
        c.setContractNo(NoGenerator.next("HT"));
        c.setName(req.name().trim());
        c.setWasteType(req.wasteType().trim());
        c.setStartDate(req.startDate());
        c.setEndDate(req.endDate());
        c.setRemark(req.remark());
        c.setCreatedByTenantId(myTenantId);
        c.applyRules(req.rules() != null ? req.rules() : initialRules(type));
        c.setQualifiedPrice(scale2(req.qualifiedPrice()));
        c.markEditedBy(myTenantId);
        contracts.save(c);
        // 主管签的合同自动分配给自己，否则签完就看不到了
        var me2 = com.wastelink.security.SecurityUtils.current();
        if (me2.role() != com.wastelink.common.UserRole.OWNER) {
            access.assign(c.getId(), me2.userId(), myTenantId);
        }
        return view(c, myTenantId);
    }

    @Transactional
    public ContractDtos.ContractView update(Long id, Long myTenantId, ContractDtos.UpdateRequest req) {
        Contract c = loadForUpdate(id, myTenantId);
        if (c.getStatus() != Contract.Status.PENDING) {
            throw BizException.badRequest("只有待确认的合同可以修改；生效中的合同如需调整请终止后重新签订");
        }
        checkDates(req.startDate(), req.endDate());
        c.setName(req.name().trim());
        c.setWasteType(req.wasteType().trim());
        c.setStartDate(req.startDate());
        c.setEndDate(req.endDate());
        c.setRemark(req.remark());
        c.applyRules(req.rules());
        c.setQualifiedPrice(scale2(req.qualifiedPrice()));
        c.markEditedBy(myTenantId);
        c.setTermsVersion(c.getTermsVersion() + 1);
        return view(c, myTenantId);
    }

    @Transactional
    public ContractDtos.ContractView confirm(Long id, Long myTenantId, Integer termsVersion) {
        Contract c = loadForUpdate(id, myTenantId);
        if (c.getStatus() != Contract.Status.PENDING) {
            throw BizException.badRequest("合同当前状态为“" + c.getStatus().label() + "”，无需确认");
        }
        if (c.getQualifiedPrice() == null) {
            // 早先创建、尚未生效的合同：须先修改合同填上合格单价
            throw BizException.badRequest(ContractDtos.QUALIFIED_PRICE_REQUIRED);
        }
        if (termsVersion == null || termsVersion != c.getTermsVersion()) {
            throw BizException.conflict("合同内容已有修改，请刷新核对后再确认");
        }
        if (myTenantId.equals(c.getSellerTenantId())) {
            c.setSellerConfirmed(true);
        } else {
            c.setBuyerConfirmed(true);
        }
        if (c.isSellerConfirmed() && c.isBuyerConfirmed()) {
            c.setStatus(Contract.Status.ACTIVE);
        }
        return view(c, myTenantId);
    }

    @Transactional
    public ContractDtos.ContractView terminate(Long id, Long myTenantId) {
        Contract c = loadForUpdate(id, myTenantId);
        if (c.getStatus() == Contract.Status.TERMINATED) {
            throw BizException.badRequest("合同已终止");
        }
        c.setStatus(Contract.Status.TERMINATED);
        return view(c, myTenantId);
    }

    /** 卖方给自己的卖料合同指定默认上游收购合同；只影响之后的新车次 */
    @Transactional
    public ContractDtos.ContractView setDefaultUpstream(Long id, Long myTenantId, Long upstreamId) {
        Contract c = loadForUpdate(id, myTenantId);
        if (!myTenantId.equals(c.getSellerTenantId())) {
            throw BizException.badRequest("只有卖料的合同可以设置默认上游");
        }
        if (c.getDefaultUpstreamId() != null && !access.scope().allows(c.getDefaultUpstreamId())) {
            throw BizException.badRequest("现在的默认上游合同没有分配给你，请由负责人修改");
        }
        if (upstreamId != null) {
            Contract up = contracts.findById(upstreamId)
                    .filter(x -> x.getType() == Contract.Type.PURCHASE && myTenantId.equals(x.getBuyerTenantId())
                            && access.canSee(x))
                    .orElseThrow(() -> BizException.notFound("收购合同"));
            if (up.getStatus() != Contract.Status.ACTIVE) {
                throw BizException.badRequest("收购合同未生效");
            }
            if (up.getSellerTenantId().equals(c.getBuyerTenantId())) {
                throw BizException.badRequest("不能向同一家买进又卖回给它");
            }
        }
        c.setDefaultUpstreamId(upstreamId);
        return view(c, myTenantId);
    }

    private ContractDtos.DefaultUpstream defaultUpstream(Contract c, Long me) {
        Long id = c.getDefaultUpstreamId();
        if (id == null || !me.equals(c.getSellerTenantId())) {
            return null;
        }
        if (!access.scope().allows(id)) {
            return new ContractDtos.DefaultUpstream(id, null, null, null, null);
        }
        Contract up = contracts.findById(id).orElseThrow();
        return new ContractDtos.DefaultUpstream(id, up.getContractNo(), up.getName(),
                tenants.findById(up.getSellerTenantId()).map(Tenant::getName).orElse(null), up.getStatus().label());
    }

    /** 设置本企业投入该合同的车辆和司机；对方企业的车辆司机不受影响。 */
    @Transactional
    public ContractDtos.ContractView setFleet(Long id, Long myTenantId, ContractDtos.FleetRequest req) {
        Contract c = loadForUpdate(id, myTenantId);
        if (c.getStatus() == Contract.Status.TERMINATED) {
            throw BizException.badRequest("合同已终止");
        }
        List<Vehicle> vs = vehicles.findByIdIn(req.vehicleIds());
        List<Driver> ds = drivers.findByIdIn(req.driverIds());
        if (vs.size() != req.vehicleIds().size() || vs.stream().anyMatch(v -> !v.getTenantId().equals(myTenantId))) {
            throw BizException.badRequest("只能选择本企业的车辆");
        }
        if (ds.size() != req.driverIds().size() || ds.stream().anyMatch(d -> !d.getTenantId().equals(myTenantId))) {
            throw BizException.badRequest("只能选择本企业的司机");
        }
        Set<Long> keepV = vehicles.findByIdIn(c.getVehicleIds()).stream()
                .filter(v -> !v.getTenantId().equals(myTenantId)).map(Vehicle::getId).collect(Collectors.toSet());
        Set<Long> keepD = drivers.findByIdIn(c.getDriverIds()).stream()
                .filter(d -> !d.getTenantId().equals(myTenantId)).map(Driver::getId).collect(Collectors.toSet());
        keepV.addAll(req.vehicleIds());
        keepD.addAll(req.driverIds());
        c.setVehicleIds(new HashSet<>(keepV));
        c.setDriverIds(new HashSet<>(keepD));
        return view(c, myTenantId);
    }

    @Transactional(readOnly = true)
    public PageResult<ContractDtos.ContractSummary> search(Long myTenantId, Contract.Status status,
                                                           Contract.Type type, String kw, int page, int size) {
        var scope = access.scope();
        Page<Contract> p = contracts.searchVisible(myTenantId, scope.all(), scope.idsForQuery(), status, type, kw,
                PageRequest.of(page, Math.min(size, 100)));
        Set<Long> ids = p.stream().flatMap(c -> java.util.stream.Stream.of(c.getSellerTenantId(), c.getBuyerTenantId()))
                .collect(Collectors.toSet());
        Map<Long, String> names = tenants.findAllById(ids).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));
        return PageResult.of(p, c -> new ContractDtos.ContractSummary(c.getId(), c.getContractNo(), c.getName(),
                c.getType(), c.getType().label(), c.getWasteType(), c.getStartDate(), c.getEndDate(), c.getStatus(),
                c.getStatus().label(), names.get(c.getSellerTenantId()), names.get(c.getBuyerTenantId()),
                myTenantId.equals(c.getSellerTenantId()) ? "SELLER" : "BUYER", awaitingMe(c, myTenantId)));
    }

    @Transactional(readOnly = true)
    public ContractDtos.ContractView get(Long id, Long myTenantId) {
        return view(loadVisible(id, myTenantId), myTenantId);
    }

    /**
     * 合同组合：供应端 ↔ 供应链服务企业、供应链服务企业之间（收购）；供应链服务企业或供应端 ↔ 垃圾焚烧厂（供货）。
     */
    private static Contract.Type resolveParties(Contract c, Tenant me, Tenant other,
                                                ContractDtos.Side mySide) {
        TenantType a = me.getType();
        TenantType b = other.getType();
        if (a == TenantType.SUPPLIER && b == TenantType.SUPPLY_CHAIN) {
            c.setSellerTenantId(me.getId());
            c.setBuyerTenantId(other.getId());
            return Contract.Type.PURCHASE;
        }
        if (a == TenantType.SUPPLY_CHAIN && b == TenantType.SUPPLIER) {
            c.setSellerTenantId(other.getId());
            c.setBuyerTenantId(me.getId());
            return Contract.Type.PURCHASE;
        }
        if (a == TenantType.SUPPLY_CHAIN && b == TenantType.SUPPLY_CHAIN) {
            if (mySide == null) {
                throw BizException.badRequest("双方都是供应链服务企业，请选择本企业是买料还是卖料");
            }
            boolean selling = mySide == ContractDtos.Side.SELLER;
            c.setSellerTenantId(selling ? me.getId() : other.getId());
            c.setBuyerTenantId(selling ? other.getId() : me.getId());
            return Contract.Type.PURCHASE;
        }
        // 供货：供应链服务企业或供应端（直签，需求 19）→ 垃圾焚烧厂
        if ((a == TenantType.SUPPLY_CHAIN || a == TenantType.SUPPLIER) && b == TenantType.INCINERATOR) {
            c.setSellerTenantId(me.getId());
            c.setBuyerTenantId(other.getId());
            return Contract.Type.SUPPLY;
        }
        if (a == TenantType.INCINERATOR && (b == TenantType.SUPPLY_CHAIN || b == TenantType.SUPPLIER)) {
            c.setSellerTenantId(other.getId());
            c.setBuyerTenantId(me.getId());
            return Contract.Type.SUPPLY;
        }
        throw BizException.badRequest(a.label() + "不能与" + b.label() + "直接签订合同");
    }

    private PricingRules initialRules(Contract.Type type) {
        PriceTemplate t = templates.findByDefaultTemplateTrue()
                .orElseThrow(() -> BizException.notFound("平台默认价格模板"));
        PricingRules r = t.toRules();
        if (type == Contract.Type.SUPPLY) {
            return r;
        }
        // 收购价暂不设平台默认值：保留档位结构和含水率规则，单价由双方填写
        List<PriceTier> blank = r.tiers().stream()
                .map(x -> new PriceTier(x.minCalorific(), x.maxCalorific(), null, x.rejected())).toList();
        return new PricingRules(blank, r.moistureThreshold(), r.moistureDeductionRate(), r.moistureRejectThreshold());
    }

    private static java.math.BigDecimal scale2(java.math.BigDecimal v) {
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static void checkDates(java.time.LocalDate start, java.time.LocalDate end) {
        if (end.isBefore(start)) {
            throw BizException.badRequest("合同结束日期不能早于开始日期");
        }
    }

    private static boolean awaitingMe(Contract c, Long me) {
        if (c.getStatus() != Contract.Status.PENDING) {
            return false;
        }
        return me.equals(c.getSellerTenantId()) ? !c.isSellerConfirmed() : !c.isBuyerConfirmed();
    }

    /** 本企业可分配的账号（主管、操作员）及是否已分配到该合同 */
    @Transactional(readOnly = true)
    public List<ContractDtos.Member> members(Long id, Long myTenantId) {
        loadVisible(id, myTenantId);
        Set<Long> assigned = new HashSet<>(assignedUserIds(id, myTenantId));
        return users.findByTenantIdOrderById(myTenantId).stream()
                .filter(u -> u.getRole() != UserRole.OWNER && u.isEnabled())
                .map(u -> new ContractDtos.Member(u.getId(), u.getDisplayName(), u.getUsername(), u.getRole().name(),
                        u.getRole().label(), assigned.contains(u.getId())))
                .toList();
    }

    /** 设置本企业哪些主管、操作员负责这份合同；对方企业的分配不受影响 */
    @Transactional
    public List<ContractDtos.Member> setMembers(Long id, Long myTenantId, Set<Long> userIds) {
        loadVisible(id, myTenantId);
        Map<Long, AppUser> mine = users.findByTenantIdOrderById(myTenantId).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        for (Long uid : userIds) {
            AppUser u = mine.get(uid);
            if (u == null) {
                throw BizException.badRequest("只能分配本企业的账号");
            }
            if (u.getRole() == UserRole.OWNER) {
                throw BizException.badRequest("负责人可以看到全部合同，无需分配");
            }
        }
        jdbc.update("DELETE FROM contract_assignment WHERE contract_id = ? AND tenant_id = ?", id, myTenantId);
        userIds.forEach(uid -> access.assign(id, uid, myTenantId));
        return members(id, myTenantId);
    }

    private List<Long> assignedUserIds(Long contractId, Long myTenantId) {
        return jdbc.queryForList("SELECT user_id FROM contract_assignment WHERE contract_id = ? AND tenant_id = ?",
                Long.class, contractId, myTenantId);
    }

    private List<String> assigneeNames(Long contractId, Long myTenantId) {
        return jdbc.queryForList("""
                SELECT u.display_name FROM contract_assignment a JOIN app_user u ON u.id = a.user_id
                WHERE a.contract_id = ? AND a.tenant_id = ? ORDER BY u.id
                """, String.class, contractId, myTenantId);
    }

    ContractDtos.ContractView view(Contract c, Long me) {
        Map<Long, Tenant> ts = tenants.findAllById(List.of(c.getSellerTenantId(), c.getBuyerTenantId())).stream()
                .collect(Collectors.toMap(Tenant::getId, Function.identity()));
        Tenant s = ts.get(c.getSellerTenantId());
        Tenant b = ts.get(c.getBuyerTenantId());
        var seller = new ContractDtos.Party(s.getId(), s.getName(), s.getType(), s.getType().label(), c.isSellerConfirmed());
        var buyer = new ContractDtos.Party(b.getId(), b.getName(), b.getType(), b.getType().label(), c.isBuyerConfirmed());
        var vs = vehicles.findByIdIn(c.getVehicleIds()).stream()
                .map(v -> new ContractDtos.FleetItem(v.getId(), v.getTenantId(), v.getPlateNo())).toList();
        var ds = drivers.findByIdIn(c.getDriverIds()).stream()
                .map(d -> new ContractDtos.FleetItem(d.getId(), d.getTenantId(),
                        d.getName() + "（" + d.getEmploymentType().label() + "）")).toList();
        PricingRules r = c.toRules();
        return new ContractDtos.ContractView(c.getId(), c.getContractNo(), c.getName(), c.getType(),
                c.getType().label(), c.getWasteType(), c.getStartDate(), c.getEndDate(), c.getStatus(),
                c.getStatus().label(), seller, buyer, me.equals(c.getSellerTenantId()) ? "SELLER" : "BUYER",
                awaitingMe(c, me), r.tiers(), r.moistureThreshold(), r.moistureDeductionRate(),
                r.moistureRejectThreshold(), c.getQualifiedPrice(), c.getTermsVersion(), vs, ds, assigneeNames(c.getId(), me), c.getRemark(),
                defaultUpstream(c, me), c.getCreatedAt(), c.getUpdatedAt());
    }
}
