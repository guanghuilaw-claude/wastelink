package com.wastelink.fleet;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.common.TenantType;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 车辆、司机管理。由供应端或供应链服务企业录入本企业的车辆和司机。 */
@RestController
@RequestMapping("/api/fleet")
public class FleetController {
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;

    public FleetController(VehicleRepository vehicles, DriverRepository drivers) {
        this.vehicles = vehicles;
        this.drivers = drivers;
    }

    @GetMapping("/vehicles")
    public ApiResponse<List<FleetDtos.VehicleView>> listVehicles() {
        return ApiResponse.ok(vehicles.findByTenantIdOrderByPlateNo(SecurityUtils.tenantId()).stream()
                .map(FleetDtos.VehicleView::of).toList());
    }

    @PostMapping("/vehicles")
    @Transactional
    public ApiResponse<FleetDtos.VehicleView> createVehicle(@Valid @RequestBody FleetDtos.VehicleRequest req) {
        requireCarrier();
        Long tid = SecurityUtils.tenantId();
        String plate = FleetDtos.normalizePlate(req.plateNo());
        if (vehicles.existsByTenantIdAndPlateNo(tid, plate)) {
            throw BizException.conflict("车牌号 " + plate + " 已存在");
        }
        Vehicle v = new Vehicle();
        v.setTenantId(tid);
        fill(v, req, plate);
        return ApiResponse.ok(FleetDtos.VehicleView.of(vehicles.save(v)));
    }

    @PutMapping("/vehicles/{id}")
    @Transactional
    public ApiResponse<FleetDtos.VehicleView> updateVehicle(@PathVariable Long id,
                                                            @Valid @RequestBody FleetDtos.VehicleRequest req) {
        requireCarrier();
        Long tid = SecurityUtils.tenantId();
        Vehicle v = vehicles.findByIdAndTenantId(id, tid).orElseThrow(() -> BizException.notFound("车辆"));
        String plate = FleetDtos.normalizePlate(req.plateNo());
        if (!plate.equals(v.getPlateNo()) && vehicles.existsByTenantIdAndPlateNo(tid, plate)) {
            throw BizException.conflict("车牌号 " + plate + " 已存在");
        }
        fill(v, req, plate);
        return ApiResponse.ok(FleetDtos.VehicleView.of(v));
    }

    @GetMapping("/drivers")
    public ApiResponse<List<FleetDtos.DriverView>> listDrivers() {
        return ApiResponse.ok(drivers.findByTenantIdOrderByName(SecurityUtils.tenantId()).stream()
                .map(FleetDtos.DriverView::of).toList());
    }

    @PostMapping("/drivers")
    @Transactional
    public ApiResponse<FleetDtos.DriverView> createDriver(@Valid @RequestBody FleetDtos.DriverRequest req) {
        requireCarrier();
        Driver d = new Driver();
        d.setTenantId(SecurityUtils.tenantId());
        fill(d, req);
        return ApiResponse.ok(FleetDtos.DriverView.of(drivers.save(d)));
    }

    @PutMapping("/drivers/{id}")
    @Transactional
    public ApiResponse<FleetDtos.DriverView> updateDriver(@PathVariable Long id,
                                                          @Valid @RequestBody FleetDtos.DriverRequest req) {
        requireCarrier();
        Driver d = drivers.findByIdAndTenantId(id, SecurityUtils.tenantId())
                .orElseThrow(() -> BizException.notFound("司机"));
        fill(d, req);
        return ApiResponse.ok(FleetDtos.DriverView.of(d));
    }

    private static void requireCarrier() {
        SecurityUtils.requireTenantType(TenantType.SUPPLIER, TenantType.SUPPLY_CHAIN);
    }

    private static void fill(Vehicle v, FleetDtos.VehicleRequest req, String plate) {
        v.setPlateNo(plate);
        v.setVehicleType(req.vehicleType());
        v.setLoadCapacityTon(req.loadCapacityTon());
        v.setEnabled(req.enabled());
        v.setRemark(req.remark());
    }

    private static void fill(Driver d, FleetDtos.DriverRequest req) {
        d.setName(req.name().trim());
        d.setPhone(req.phone());
        // 编辑时前端拿到的是脱敏后的身份证号，原样回传则不覆盖
        if (req.idCardNo() != null && !req.idCardNo().contains("*")) {
            d.setIdCardNo(req.idCardNo().isEmpty() ? null : req.idCardNo().toUpperCase());
        }
        d.setLicenseNo(req.licenseNo());
        d.setEmploymentType(req.employmentType());
        d.setEnabled(req.enabled());
        d.setRemark(req.remark());
    }
}
