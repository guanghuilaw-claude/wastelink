package com.wastelink.fleet;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class FleetDtos {

    private FleetDtos() {
    }

    /** 车牌：省份简称 + 字母 + 5–6 位字母数字（含新能源车牌）。 */
    static final String PLATE_REGEX =
            "^[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-HJ-NP-Z][A-HJ-NP-Z0-9]{4,5}[A-HJ-NP-Z0-9挂学警港澳]$";

    public record VehicleRequest(
            @NotBlank(message = "请填写车牌号") @Pattern(regexp = PLATE_REGEX, message = "车牌号格式不正确") String plateNo,
            @Size(max = 32) String vehicleType,
            @DecimalMin("0") BigDecimal loadCapacityTon,
            @Size(max = 256) String remark,
            Boolean enabled) {
    }

    public record VehicleView(Long id, String plateNo, String vehicleType, BigDecimal loadCapacityTon,
                              String remark, boolean enabled) {
        public static VehicleView of(Vehicle v) {
            return new VehicleView(v.getId(), v.getPlateNo(), v.getVehicleType(), v.getLoadCapacityTon(),
                    v.getRemark(), v.isEnabled());
        }
    }

    public record DriverRequest(
            @NotBlank(message = "请填写司机姓名") @Size(max = 32) String name,
            @Size(max = 32) String phone,
            @Size(max = 32) String idCardNo,
            @Size(max = 32) String licenseNo,
            @NotNull(message = "请选择雇佣或挂靠") EmploymentType employmentType,
            @Size(max = 256) String remark,
            Boolean enabled) {
    }

    public record DriverView(Long id, String name, String phone, String idCardNo, String licenseNo,
                             EmploymentType employmentType, String employmentTypeLabel, String remark,
                             boolean enabled) {
        public static DriverView of(Driver d) {
            return new DriverView(d.getId(), d.getName(), d.getPhone(), maskIdCard(d.getIdCardNo()), d.getLicenseNo(),
                    d.getEmploymentType(), d.getEmploymentType().label(), d.getRemark(), d.isEnabled());
        }

        /** 身份证号只显示前 3 位和后 4 位。 */
        static String maskIdCard(String id) {
            if (id == null || id.length() < 8) {
                return id;
            }
            return id.substring(0, 3) + "*".repeat(id.length() - 7) + id.substring(id.length() - 4);
        }
    }
}
