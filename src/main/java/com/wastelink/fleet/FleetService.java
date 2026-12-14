package com.wastelink.fleet;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wastelink.common.BusinessException;
import com.wastelink.fleet.FleetDtos.DriverRequest;
import com.wastelink.fleet.FleetDtos.DriverView;
import com.wastelink.fleet.FleetDtos.VehicleRequest;
import com.wastelink.fleet.FleetDtos.VehicleView;
import com.wastelink.security.CurrentUser;
import com.wastelink.tenant.TenantType;

/** 车辆和司机管理：供应端和供应链服务企业可用，数据限定在本企业。 */
@Service
public class FleetService {

    private final VehicleRepository vehicles;
    private final DriverRepository drivers;

    public FleetService(VehicleRepository vehicles, DriverRepository drivers) {
        this.vehicles = vehicles;
        this.drivers = drivers;
    }

    @Transactional(readOnly = true)
    public List<VehicleView> listVehicles() {
        return vehicles.findByTenantIdOrderByPlateNo(tenantId()).stream().map(VehicleView::of).toList();
    }

    @Transactional
    public VehicleView createVehicle(VehicleRequest req) {
        Long tid = tenantId();
        if (vehicles.existsByTenantIdAndPlateNo(tid, req.plateNo())) {
            throw BusinessException.conflict("车牌号 " + req.plateNo() + " 已登记");
        }
        Vehicle v = new Vehicle(tid);
        apply(v, req);
        return VehicleView.of(vehicles.save(v));
    }

    @Transactional
    public VehicleView updateVehicle(Long id, VehicleRequest req) {
        Vehicle v = vehicles.findByIdAndTenantId(id, tenantId()).orElseThrow(() -> BusinessException.notFound("车辆"));
        if (!v.getPlateNo().equals(req.plateNo()) && vehicles.existsByTenantIdAndPlateNo(v.getTenantId(), req.plateNo())) {
            throw BusinessException.conflict("车牌号 " + req.plateNo() + " 已登记");
        }
        apply(v, req);
        return VehicleView.of(v);
    }

    @Transactional(readOnly = true)
    public List<DriverView> listDrivers() {
        return drivers.findByTenantIdOrderByName(tenantId()).stream().map(DriverView::of).toList();
    }

    @Transactional
    public DriverView createDriver(DriverRequest req) {
        Driver d = new Driver(tenantId());
        apply(d, req);
        return DriverView.of(drivers.save(d));
    }

    @Transactional
    public DriverView updateDriver(Long id, DriverRequest req) {
        Driver d = drivers.findByIdAndTenantId(id, tenantId()).orElseThrow(() -> BusinessException.notFound("司机"));
        apply(d, req);
        return DriverView.of(d);
    }

    private static Long tenantId() {
        CurrentUser cu = CurrentUser.get();
        Long tid = cu.requireTenantId();
        if (cu.tenantType() == TenantType.INCINERATOR) {
            throw BusinessException.forbidden("车辆和司机由供应端或供应链服务企业管理");
        }
        return tid;
    }

    private static void apply(Vehicle v, VehicleRequest req) {
        v.setPlateNo(req.plateNo());
        v.setVehicleType(req.vehicleType());
        v.setLoadCapacityTon(req.loadCapacityTon());
        v.setRemark(req.remark());
        if (req.enabled() != null) {
            v.setEnabled(req.enabled());
        }
    }

    private static void apply(Driver d, DriverRequest req) {
        d.setName(req.name());
        d.setPhone(req.phone());
        // 编辑时前端拿到的是打码后的身份证号，原样提交回来则不覆盖
        if (req.idCardNo() == null || !req.idCardNo().contains("*")) {
            d.setIdCardNo(req.idCardNo());
        }
        d.setLicenseNo(req.licenseNo());
        d.setEmploymentType(req.employmentType());
        d.setRemark(req.remark());
        if (req.enabled() != null) {
            d.setEnabled(req.enabled());
        }
    }
}
