package com.wastelink.fleet;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public final class FleetDtos {
    private FleetDtos() {
    }

    public record VehicleRequest(
            @NotBlank(message = "车牌号不能为空") @Size(max = 20) String plateNo,
            @Size(max = 50) String vehicleType,
            @DecimalMin("0") BigDecimal loadCapacityTon,
            boolean enabled,
            @Size(max = 500) String remark) {
    }

    public record VehicleView(Long id, Long tenantId, String plateNo, String vehicleType, BigDecimal loadCapacityTon,
                              boolean enabled, String remark) {
        public static VehicleView of(Vehicle v) {
            return new VehicleView(v.getId(), v.getTenantId(), v.getPlateNo(), v.getVehicleType(),
                    v.getLoadCapacityTon(), v.isEnabled(), v.getRemark());
        }
    }

    public record DriverRequest(
            @NotBlank(message = "司机姓名不能为空") @Size(max = 50) String name,
            @Size(max = 30) String phone,
            // 允许原样回传脱敏值（前 6 位 + 8 个 * + 后 4 位），此时不覆盖
            @Pattern(regexp = "^$|^[0-9]{17}[0-9Xx]$|^[0-9]{6}\\*{8}[0-9]{3}[0-9Xx]$", message = "身份证号格式不正确") String idCardNo,
            @Size(max = 30) String licenseNo,
            @NotNull(message = "请选择雇佣或挂靠") Driver.EmploymentType employmentType,
            boolean enabled,
            @Size(max = 500) String remark) {
    }

    public record DriverView(Long id, Long tenantId, String name, String phone, String idCardNo, String licenseNo,
                             Driver.EmploymentType employmentType, String employmentTypeLabel, boolean enabled,
                             String remark) {
        public static DriverView of(Driver d) {
            return new DriverView(d.getId(), d.getTenantId(), d.getName(), d.getPhone(), maskIdCard(d.getIdCardNo()),
                    d.getLicenseNo(), d.getEmploymentType(), d.getEmploymentType().label(), d.isEnabled(),
                    d.getRemark());
        }

        /** 身份证号只显示前 6 位和后 4 位 */
        static String maskIdCard(String s) {
            if (s == null || s.length() < 10) {
                return s;
            }
            return s.substring(0, 6) + "********" + s.substring(s.length() - 4);
        }
    }

    /** 车牌号统一为大写、去空格 */
    public static String normalizePlate(String plate) {
        return plate == null ? null : plate.replaceAll("\\s+", "").toUpperCase();
    }
}
