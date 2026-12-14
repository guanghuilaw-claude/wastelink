package com.wastelink.pricing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一套完整的计价规则（平台模板或合同快照）。
 *
 * @param moistureThreshold       含水率超过此值（%）降价
 * @param moistureDeductionRate   降价比例，0.10 表示降 10%
 * @param moistureRejectThreshold 含水率超过此值（%）拒收
 */
public record PricingRules(
        @NotEmpty(message = "至少需要一个热值档位") List<@Valid PriceTier> tiers,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal moistureThreshold,
        @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal moistureDeductionRate,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal moistureRejectThreshold) {
}
