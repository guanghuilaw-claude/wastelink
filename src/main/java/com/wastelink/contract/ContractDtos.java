package com.wastelink.contract;

import com.wastelink.common.TenantType;
import com.wastelink.pricing.PriceTier;
import com.wastelink.pricing.PricingRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public final class ContractDtos {
    static final String QUALIFIED_PRICE_REQUIRED = "请填写合格单价（未抽检的车次视为合格，按此单价结算）";

    private ContractDtos() {
    }

    /**
     * 新建合同。rules 不传时：供货合同带入平台默认价格模板；收购合同带入模板的档位结构和含水率规则，但单价留空由双方填写。
     * qualifiedPrice：合格单价，必填。检测为抽检，未抽检车次视为合格，按此单价计价、不扣含水率（需求 6.5）。
     * mySide：双方都是供应链服务企业时必填，本企业是卖料（SELLER）还是买料（BUYER）；其他组合由企业类型决定。
     */
    public record CreateRequest(
            @NotNull(message = "请选择合同对方") Long counterpartyTenantId,
            @NotBlank(message = "合同名称不能为空") @Size(max = 200) String name,
            @NotBlank(message = "固废品类不能为空") @Size(max = 100) String wasteType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @Valid PricingRules rules,
            @NotNull(message = QUALIFIED_PRICE_REQUIRED)
            @DecimalMin(value = "0", message = "合格单价不能为负数") BigDecimal qualifiedPrice,
            @Size(max = 1000) String remark,
            Side mySide) {
    }

    public enum Side { SELLER, BUYER }

    /** contractId 传 null 表示取消 */
    public record DefaultUpstreamRequest(Long contractId) {
    }

    /** 默认上游合同。没有分配给当前账号时只有 contractId。 */
    public record DefaultUpstream(Long contractId, String contractNo, String name, String sellerName,
                                  String statusLabel) {
    }

    public record UpdateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 100) String wasteType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull @Valid PricingRules rules,
            @NotNull(message = QUALIFIED_PRICE_REQUIRED)
            @DecimalMin(value = "0", message = "合格单价不能为负数") BigDecimal qualifiedPrice,
            @Size(max = 1000) String remark) {
    }

    /** 设置本企业投入该合同的车辆和司机（只影响本企业自己的车辆、司机）。 */
    public record FleetRequest(@NotNull Set<Long> vehicleIds, @NotNull Set<Long> driverIds) {
    }

    /** 负责人把合同分配给本企业的主管、操作员（需求 3.1） */
    public record MembersRequest(@NotNull Set<Long> userIds) {
    }

    public record Member(Long userId, String displayName, String username, String role, String roleLabel,
                         boolean assigned) {
    }

    public record Party(Long tenantId, String name, TenantType type, String typeLabel, boolean confirmed) {
    }

    public record FleetItem(Long id, Long tenantId, String label) {
    }

    public record ContractView(Long id, String contractNo, String name, Contract.Type type, String typeLabel,
                               String wasteType, LocalDate startDate, LocalDate endDate,
                               Contract.Status status, String statusLabel, Party seller, Party buyer,
                               String mySide, boolean awaitingMyConfirmation,
                               List<PriceTier> tiers, BigDecimal moistureThreshold,
                               BigDecimal moistureDeductionRate, BigDecimal moistureRejectThreshold,
                               BigDecimal qualifiedPrice, int termsVersion, List<FleetItem> vehicles, List<FleetItem> drivers,
                               List<String> assignees, String remark, DefaultUpstream defaultUpstream, Instant createdAt, Instant updatedAt) {
    }

    public record ContractSummary(Long id, String contractNo, String name, Contract.Type type, String typeLabel,
                                  String wasteType, LocalDate startDate, LocalDate endDate, Contract.Status status,
                                  String statusLabel, String sellerName, String buyerName, String mySide,
                                  boolean awaitingMyConfirmation) {
    }
}
