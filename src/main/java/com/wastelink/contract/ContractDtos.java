package com.wastelink.contract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import com.wastelink.pricing.PricingDtos.RuleDto;
import com.wastelink.tenant.TenantType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class ContractDtos {

    private ContractDtos() {
    }

    /**
     * 新建合同。rule 留空时：供货合同带入平台默认价格模板；收购合同带入默认档位分界，单价待双方填写。
     * unsampledUnitPrice：未抽检车次视为合格，按此单价结算；草稿可留空，提交前必须填写。
     */
    public record CreateContractRequest(
            @NotNull(message = "请选择合同类型") ContractType type,
            @NotNull(message = "请选择合作方") Long counterpartyTenantId,
            @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9\\-_/]*$", message = "合同编号只能包含字母、数字和 -_/") String contractNo,
            @NotBlank(message = "请填写合同名称") @Size(max = 128) String title,
            @Size(max = 64) String wasteType,
            @NotNull(message = "请填写开始日期") LocalDate startDate,
            @NotNull(message = "请填写结束日期") LocalDate endDate,
            @Size(max = 1000) String remark,
            @DecimalMin(value = "0", message = "合格单价不能为负数") @Digits(integer = 10, fraction = 2) BigDecimal unsampledUnitPrice,
            @Valid RuleDto rule) {
    }

    public record UpdateContractRequest(
            @NotBlank(message = "请填写合同名称") @Size(max = 128) String title,
            @Size(max = 64) String wasteType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @Size(max = 1000) String remark,
            @DecimalMin(value = "0", message = "合格单价不能为负数") @Digits(integer = 10, fraction = 2) BigDecimal unsampledUnitPrice,
            @NotNull @Valid RuleDto rule) {
    }

    /** 设置本企业在该合同下运营的车辆和司机（只影响本企业的车辆司机）。 */
    public record FleetAssignmentRequest(@NotNull Set<Long> vehicleIds, @NotNull Set<Long> driverIds) {
    }

    public record PartyView(Long tenantId, String name, TenantType type, String typeLabel) {
    }

    public record AssignedVehicle(Long id, String plateNo, Long ownerTenantId) {
    }

    public record AssignedDriver(Long id, String name, String employmentTypeLabel, Long ownerTenantId) {
    }

    public record ContractSummary(Long id, String contractNo, ContractType type, String typeLabel, String title,
                                  String wasteType, PartyView seller, PartyView buyer, String myRole,
                                  LocalDate startDate, LocalDate endDate, ContractStatus status, String statusLabel,
                                  boolean awaitingMyConfirm) {
    }

    public record ContractView(Long id, String contractNo, ContractType type, String typeLabel, String title,
                               String wasteType, PartyView seller, PartyView buyer, String myRole,
                               LocalDate startDate, LocalDate endDate, ContractStatus status, String statusLabel,
                               String remark, RuleDto rule, List<String> ruleProblems, BigDecimal unsampledUnitPrice,
                               List<AssignedVehicle> vehicles, List<AssignedDriver> drivers,
                               boolean canEdit, boolean canSubmit, boolean canConfirm, boolean canTerminate,
                               OffsetDateTime activatedAt, long version) {
    }
}
