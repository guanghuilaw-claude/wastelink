package com.wastelink.pricing;

import java.math.BigDecimal;

/**
 * 含水率规则。任一字段为空表示不启用该项。
 *
 * @param discountThreshold 含水率超过此值（%）降价
 * @param discountRate      降价比例，0.10 表示降 10%
 * @param rejectThreshold   含水率超过此值（%）拒收
 */
public record MoistureRule(BigDecimal discountThreshold, BigDecimal discountRate, BigDecimal rejectThreshold) {

    public static final MoistureRule NONE = new MoistureRule(null, null, null);

    public boolean rejects(BigDecimal moisturePct) {
        return rejectThreshold != null && moisturePct.compareTo(rejectThreshold) > 0;
    }

    public boolean discounts(BigDecimal moisturePct) {
        return discountThreshold != null && discountRate != null
                && discountRate.signum() > 0
                && moisturePct.compareTo(discountThreshold) > 0;
    }
}
