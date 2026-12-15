package com.wastelink.contract;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.wastelink.common.BusinessException;
import com.wastelink.common.PageResult;
import com.wastelink.contract.ContractDtos.AssignedDriver;
import com.wastelink.contract.ContractDtos.AssignedVehicle;
import com.wastelink.contract.ContractDtos.ContractSummary;
import com.wastelink.contract.ContractDtos.ContractView;
import com.wastelink.contract.ContractDtos.CreateContractRequest;
import com.wastelink.contract.ContractDtos.FleetAssignmentRequest;
import com.wastelink.contract.ContractDtos.PartyView;
import com.wastelink.contract.ContractDtos.UpdateContractRequest;
import com.wastelink.fleet.Driver;
import com.wastelink.fleet.DriverRepository;
import com.wastelink.fleet.Vehicle;
import com.wastelink.fleet.VehicleRepository;
import com.wastelink.pricing.PriceTemplateService;
import com.wastelink.pricing.PriceTier;
import com.wastelink.pricing.PricingDtos.RuleDto;
import com.wastelink.pricing.PricingRule;
import com.wastelink.pricing.TierType;
import com.wastelink.security.CurrentUser;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;

@Service
public class ContractService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ContractRepository contracts;
    private final TenantRepository tenants;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final PriceTemplateService templates;

    public ContractService(ContractRepository contracts, TenantRepository tenants, VehicleRepository vehicles,
                           DriverRepository drivers, PriceTemplateService templates) {
        this.contracts = contracts;
        this.tenants = tenants;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.templates = templates;
    }

    // ---------- 查询 ----------

    @Transactional(readOnly = true)
    public PageResult<ContractSummary> list(ContractType type, ContractStatus status, int page, int size) {
        Long me = CurrentUser.get().requireTenantId();
        var result = contracts.findForTenant(me, type, status,
                PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, Tenant> names = loadTenants(result.getContent().stream()
                .flatMap(c -> java.util.stream.Stream.of(c.getSellerTenantId(), c.getBuyerTenantId()))
                .collect(Collectors.toSet()));
        return PageResult.of(result, c -> new ContractSummary(c.getId(), c.getContractNo(), c.getType(),
                c.getType().label(), c.getTitle(), c.getWasteType(), party(names.get(c.getSellerTenantId())),
                party(names.get(c.getBuyerTenantId())), myRole(c, me), c.getStartDate(), c.getEndDate(),
                c.getStatus(), c.getStatus().label(), awaitingConfirmBy(c, me)));
    }

    @Transactional(readOnly = true)
    public ContractView get(Long id) {
        Long me = CurrentUser.get().requireTenantId();
        return view(load(id, me), me);
    }

    /** 当前企业作为一方的合同的定价规则。 */
    @Transactional(readOnly = true)
    public PricingRule ruleForCurrentTenant(Long id) {
        return load(id, CurrentUser.get().requireTenantId()).toRule();
    }

    // ---------- 新建与修改 ----------

    @Transactional
    public ContractView create(CreateContractRequest req) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("新建合同");
        Long me = cu.requireTenantId();
        Tenant other = tenants.findById(req.counterpartyTenantId())
                .filter(Tenant::isActive)
                .orElseThrow(() -> BusinessException.notFound("合作方企业"));
        if (other.getId().equals(me)) {
            throw BusinessException.badRequest("不能和本企业签合同");
        }
        ContractType type = req.type();
        Long seller;
        Long buyer;
        if (type.canSell(cu.tenantType()) && type.canBuy(other.getType())) {
            seller = me;
            buyer = other.getId();
        } else if (type.canBuy(cu.tenantType()) && type.canSell(other.getType())) {
            seller = other.getId();
            buyer = me;
        } else {
            throw BusinessException.badRequest(type.label() + "不能在" + cu.tenantType().label() + "和"
                    + other.getType().label() + "之间签订");
        }
        checkDates(req.startDate(), req.endDate());

        String no = StringUtils.hasText(req.contractNo()) ? req.contractNo().trim() : generateNo();
        if (contracts.existsByContractNo(no)) {
            throw BusinessException.conflict("合同编号 " + no + " 已存在");
        }
        Contract c = new Contract(no, type, seller, buyer, me);
        c.setTitle(req.title());
        c.setWasteType(req.wasteType());
        c.setStartDate(req.startDate());
        c.setEndDate(req.endDate());
        c.setRemark(req.remark());
        c.setUnsampledUnitPrice(req.unsampledUnitPrice());
        PricingRule rule = req.rule() != null ? req.rule().toRule() : initialRule(type);
        PriceTemplateService.validate(rule);
        c.applyRule(rule);
        contracts.save(c);
        return view(c, me);
    }

    @Transactional
    public ContractView update(Long id, UpdateContractRequest req) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("修改合同");
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (!c.getStatus().editable()) {
            throw BusinessException.badRequest("合同" + c.getStatus().label() + "，不能修改");
        }
        checkDates(req.startDate(), req.endDate());
        PricingRule rule = req.rule().toRule();
        PriceTemplateService.validate(rule);
        c.setTitle(req.title());
        c.setWasteType(req.wasteType());
        c.setStartDate(req.startDate());
        c.setEndDate(req.endDate());
        c.setRemark(req.remark());
        c.setUnsampledUnitPrice(req.unsampledUnitPrice());
        c.applyRule(rule);
        c.markEdited();
        return view(c, me);
    }

    // ---------- 状态流转 ----------

    @Transactional
    public ContractView submit(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("提交合同");
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (c.getStatus() != ContractStatus.DRAFT) {
            throw BusinessException.badRequest("只有草稿状态的合同可以提交");
        }
        PriceTemplateService.validate(c.toRule());
        requireQualifiedPrice(c);
        c.submit(me);
        return view(c, me);
    }

    @Transactional
    public ContractView confirm(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("确认合同");
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (!awaitingConfirmBy(c, me)) {
            throw BusinessException.badRequest("该合同当前不需要你方确认");
        }
        PriceTemplateService.validate(c.toRule());
        requireQualifiedPrice(c);
        c.activate();
        return view(c, me);
    }

    @Transactional
    public ContractView sendBack(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("退回合同");
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (!awaitingConfirmBy(c, me)) {
            throw BusinessException.badRequest("该合同当前不需要你方确认");
        }
        c.sendBack();
        return view(c, me);
    }

    @Transactional
    public ContractView terminate(Long id) {
        CurrentUser cu = CurrentUser.get();
        cu.requireManager("终止合同");
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (c.getStatus() != ContractStatus.ACTIVE) {
            throw BusinessException.badRequest("只有生效中的合同可以终止");
        }
        c.terminate();
        return view(c, me);
    }

    // ---------- 车辆司机 ----------

    @Transactional
    public ContractView assignFleet(Long id, FleetAssignmentRequest req) {
        CurrentUser cu = CurrentUser.get();
        Long me = cu.requireTenantId();
        Contract c = load(id, me);
        if (c.getStatus() == ContractStatus.TERMINATED) {
            throw BusinessException.badRequest("合同已终止");
        }
        List<Vehicle> wanted = vehicles.findByIdIn(req.vehicleIds());
        if (wanted.size() != req.vehicleIds().size() || wanted.stream().anyMatch(v -> !v.getTenantId().equals(me))) {
            throw BusinessException.badRequest("只能关联本企业登记的车辆");
        }
        List<Driver> wantedDrivers = drivers.findByIdIn(req.driverIds());
        if (wantedDrivers.size() != req.driverIds().size()
                || wantedDrivers.stream().anyMatch(d -> !d.getTenantId().equals(me))) {
            throw BusinessException.badRequest("只能关联本企业登记的司机");
        }
        // 保留对方企业关联的车辆司机，只替换本企业的
        Set<Long> keepVehicles = vehicles.findByIdIn(c.getVehicleIds()).stream()
                .filter(v -> !v.getTenantId().equals(me)).map(Vehicle::getId).collect(Collectors.toSet());
        Set<Long> keepDrivers = drivers.findByIdIn(c.getDriverIds()).stream()
                .filter(d -> !d.getTenantId().equals(me)).map(Driver::getId).collect(Collectors.toSet());
        c.getVehicleIds().clear();
        c.getVehicleIds().addAll(keepVehicles);
        c.getVehicleIds().addAll(req.vehicleIds());
        c.getDriverIds().clear();
        c.getDriverIds().addAll(keepDrivers);
        c.getDriverIds().addAll(req.driverIds());
        return view(c, me);
    }

    // ---------- 内部 ----------

    /** 签约时带入的初始价格规则。 */
    PricingRule initialRule(ContractType type) {
        PricingRule def = templates.defaultRule();
        if (type == ContractType.SUPPLY) {
            return def;
        }
        // 收购价平台不设默认值：保留档位分界和拒收档，其余档位待双方填价
        List<PriceTier> tiers = def.tiers().stream()
                .map(t -> t.type() == TierType.REJECT ? t
                        : new PriceTier(t.minKcal(), t.maxKcal(), TierType.NEGOTIATED, null))
                .toList();
        return new PricingRule(tiers, def.moisture());
    }

    /** 检测为抽检，未抽检车次视为合格，按合同约定的合格单价结算，所以生效前必须约定。 */
    private static void requireQualifiedPrice(Contract c) {
        if (c.getUnsampledUnitPrice() == null) {
            throw BusinessException.badRequest("请填写未抽检车次的合格单价（未抽检视为合格，按此单价结算）");
        }
    }

    private Contract load(Long id, Long tenantId) {
        return contracts.findForTenant(id, tenantId).orElseThrow(() -> BusinessException.notFound("合同"));
    }

    private static void checkDates(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw BusinessException.badRequest("结束日期不能早于开始日期");
        }
    }

    private static String generateNo() {
        return "HT" + LocalDate.now().format(NO_FORMAT) + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private static boolean awaitingConfirmBy(Contract c, Long tenantId) {
        return c.getStatus() == ContractStatus.PENDING_CONFIRM && c.getSubmittedByTenantId() != null
                && !c.getSubmittedByTenantId().equals(tenantId);
    }

    private static String myRole(Contract c, Long me) {
        return c.getSellerTenantId().equals(me) ? "SELLER" : "BUYER";
    }

    private Map<Long, Tenant> loadTenants(Set<Long> ids) {
        return tenants.findAllById(ids).stream().collect(Collectors.toMap(Tenant::getId, Function.identity()));
    }

    private static PartyView party(Tenant t) {
        return new PartyView(t.getId(), t.getName(), t.getType(), t.getType().label());
    }

    ContractView view(Contract c, Long me) {
        Map<Long, Tenant> names = loadTenants(new HashSet<>(List.of(c.getSellerTenantId(), c.getBuyerTenantId())));
        PricingRule rule = c.toRule();
        boolean manager = CurrentUser.get().isManager();
        boolean editable = c.getStatus().editable();
        List<AssignedVehicle> vs = vehicles.findByIdIn(c.getVehicleIds()).stream()
                .map(v -> new AssignedVehicle(v.getId(), v.getPlateNo(), v.getTenantId())).toList();
        List<AssignedDriver> ds = drivers.findByIdIn(c.getDriverIds()).stream()
                .map(d -> new AssignedDriver(d.getId(), d.getName(), d.getEmploymentType().label(), d.getTenantId()))
                .toList();
        return new ContractView(c.getId(), c.getContractNo(), c.getType(), c.getType().label(), c.getTitle(),
                c.getWasteType(), party(names.get(c.getSellerTenantId())), party(names.get(c.getBuyerTenantId())),
                myRole(c, me), c.getStartDate(), c.getEndDate(), c.getStatus(), c.getStatus().label(), c.getRemark(),
                RuleDto.of(rule), rule.validate(), c.getUnsampledUnitPrice(), vs, ds,
                manager && editable,
                manager && c.getStatus() == ContractStatus.DRAFT,
                manager && awaitingConfirmBy(c, me),
                manager && c.getStatus() == ContractStatus.ACTIVE,
                c.getActivatedAt(), c.getVersion());
    }
}
