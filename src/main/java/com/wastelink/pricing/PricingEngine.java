package com.wastelink.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 定价引擎（需求文档 v2.0 第 6 节）。
 *
 * <ol>
 *   <li>含水率超过拒收阈值（默认 60%）→ 拒收；</li>
 *   <li>按低位热值找档位，分界值归高一档；拒收档 → 拒收；议定档 → 待人工定价；</li>
 *   <li>计价档：含水率超过降价阈值（默认 46%）→ 单价按比例下调（默认 10%）；</li>
 *   <li>金额 = 净重（吨）× 单价，四舍五入到分。</li>
 * </ol>
 */
public final class PricingEngine {

    private PricingEngine() {
    }

    public static PriceQuote quote(PricingRule rule, int lhvKcal, BigDecimal moisturePct) {
        if (moisturePct == null) {
            throw new IllegalArgumentException("含水率不能为空");
        }
        MoistureRule m = rule.moisture();
        PriceTier tier = rule.tiers().stream().filter(t -> t.contains(lhvKcal)).findFirst().orElse(null);

        if (m.rejects(moisturePct)) {
            return new PriceQuote(PriceQuote.Outcome.REJECTED, tier, null, null, null,
                    "含水率 " + plain(moisturePct) + "% 超过 " + plain(m.rejectThreshold()) + "%，拒收");
        }
        if (tier == null) {
            return new PriceQuote(PriceQuote.Outcome.REJECTED, null, null, null, null,
                    "低位热值 " + lhvKcal + " 大卡不在合同档位范围内，拒收");
        }
        switch (tier.type()) {
            case REJECT -> {
                return new PriceQuote(PriceQuote.Outcome.REJECTED, tier, null, null, null,
                        "低位热值 " + lhvKcal + " 大卡（" + tier.rangeLabel() + "），拒收");
            }
            case NEGOTIATED -> {
                return new PriceQuote(PriceQuote.Outcome.NEEDS_PRICE, tier, null, null, null,
                        "低位热值 " + lhvKcal + " 大卡（" + tier.rangeLabel() + "），双方议定，需人工填价");
            }
            default -> {
                BigDecimal base = tier.price();
                if (m.discounts(moisturePct)) {
                    BigDecimal unit = base.multiply(BigDecimal.ONE.subtract(m.discountRate()))
                            .setScale(2, RoundingMode.HALF_UP);
                    return new PriceQuote(PriceQuote.Outcome.PRICED, tier, base, m.discountRate(), unit,
                            "含水率 " + plain(moisturePct) + "% 超过 " + plain(m.discountThreshold()) + "%，单价下调 "
                                    + plain(m.discountRate().movePointRight(2)) + "%");
                }
                return new PriceQuote(PriceQuote.Outcome.PRICED, tier, base, null, base.setScale(2, RoundingMode.HALF_UP),
                        null);
            }
        }
    }

    /** 金额 = 净重（吨）× 单价（元/吨），四舍五入到分。 */
    public static BigDecimal amount(BigDecimal netTon, BigDecimal unitPrice) {
        return netTon.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
