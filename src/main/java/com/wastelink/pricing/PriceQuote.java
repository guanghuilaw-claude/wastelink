package com.wastelink.pricing;

import java.math.BigDecimal;

/**
 * 一车货的计价结果。
 *
 * @param outcome      计价结论
 * @param tier         命中的热值档位（含水率拒收时也会给出，便于展示）
 * @param basePrice    档位单价（元/吨），拒收或待定价时为空
 * @param discountRate 实际适用的含水率降价比例，未降价为空
 * @param unitPrice    最终单价（元/吨），拒收或待定价时为空
 * @param note         说明（中文，直接展示给用户）
 */
public record PriceQuote(Outcome outcome, PriceTier tier, BigDecimal basePrice, BigDecimal discountRate,
                         BigDecimal unitPrice, String note) {

    public enum Outcome {
        PRICED, REJECTED, NEEDS_PRICE
    }
}
