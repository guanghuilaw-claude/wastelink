package com.wastelink.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PricingEngineTest {

    /** 需求文档 v2.0 第 6 节的默认供货价。 */
    static final PricingRule DEFAULT = new PricingRule(List.of(
            new PriceTier(null, 2200, TierType.REJECT, null),
            new PriceTier(2200, 2500, TierType.PRICED, new BigDecimal("50")),
            new PriceTier(2500, 3000, TierType.PRICED, new BigDecimal("60")),
            new PriceTier(3000, 4000, TierType.PRICED, new BigDecimal("80")),
            new PriceTier(4000, 5000, TierType.PRICED, new BigDecimal("90")),
            new PriceTier(5000, null, TierType.NEGOTIATED, null)),
            new MoistureRule(new BigDecimal("46"), new BigDecimal("0.10"), new BigDecimal("60")));

    @ParameterizedTest(name = "{0} 大卡 → {1} 元/吨")
    @CsvSource({
            "2200, 50.00",   // 分界值归高一档
            "2350, 50.00",
            "2499, 50.00",
            "2500, 60.00",   // 文档示例：正好 2500 按 60
            "2999, 60.00",
            "3000, 80.00",
            "3999, 80.00",
            "4000, 90.00",
            "4999, 90.00",
    })
    void pricedTiersWithBoundaryGoingUp(int lhv, String expected) {
        PriceQuote q = PricingEngine.quote(DEFAULT, lhv, new BigDecimal("40"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.PRICED);
        assertThat(q.unitPrice()).isEqualByComparingTo(expected);
        assertThat(q.discountRate()).isNull();
    }

    @Test
    void below2200IsRejected() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 2199, new BigDecimal("40"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.REJECTED);
        assertThat(q.unitPrice()).isNull();
        assertThat(q.note()).contains("拒收");
    }

    @Test
    void exactly5000IsNegotiated() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 5000, new BigDecimal("40"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.NEEDS_PRICE);
        assertThat(q.note()).contains("双方议定");
    }

    @Test
    void moistureExactly46IsNotDiscounted() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 2600, new BigDecimal("46.00"));
        assertThat(q.unitPrice()).isEqualByComparingTo("60.00");
        assertThat(q.discountRate()).isNull();
    }

    @Test
    void moistureAbove46IsDiscounted10Percent() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 2600, new BigDecimal("46.01"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.PRICED);
        assertThat(q.basePrice()).isEqualByComparingTo("60");
        assertThat(q.unitPrice()).isEqualByComparingTo("54.00");
        assertThat(q.note()).contains("下调 10%");
    }

    @Test
    void moistureExactly60IsDiscountedNotRejected() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 4200, new BigDecimal("60"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.PRICED);
        assertThat(q.unitPrice()).isEqualByComparingTo("81.00");
    }

    @Test
    void moistureAbove60IsRejectedEvenForHighLhv() {
        PriceQuote q = PricingEngine.quote(DEFAULT, 4200, new BigDecimal("60.5"));
        assertThat(q.outcome()).isEqualTo(PriceQuote.Outcome.REJECTED);
        assertThat(q.note()).contains("含水率 60.5% 超过 60%");
    }

    @Test
    void contractCanChangeDiscountRate() {
        PricingRule rule = new PricingRule(DEFAULT.tiers(),
                new MoistureRule(new BigDecimal("46"), new BigDecimal("0.15"), new BigDecimal("60")));
        PriceQuote q = PricingEngine.quote(rule, 3100, new BigDecimal("50"));
        assertThat(q.unitPrice()).isEqualByComparingTo("68.00");
    }

    @Test
    void amountRoundsHalfUpToCents() {
        assertThat(PricingEngine.amount(new BigDecimal("31.255"), new BigDecimal("54.00")))
                .isEqualByComparingTo("1687.77");
        assertThat(PricingEngine.amount(new BigDecimal("0.125"), new BigDecimal("50.00")))
                .isEqualByComparingTo("6.25");
    }

    @Test
    void defaultRuleIsValid() {
        assertThat(DEFAULT.validate()).isEmpty();
    }

    @Test
    void validationCatchesGapsAndMissingPrices() {
        PricingRule bad = new PricingRule(List.of(
                new PriceTier(1000, 2500, TierType.PRICED, null),
                new PriceTier(2600, 3000, TierType.REJECT, new BigDecimal("1"))),
                MoistureRule.NONE);
        assertThat(bad.validate()).containsExactlyInAnyOrder(
                "第一个档位不能设下限（需覆盖最低热值）",
                "最后一个档位不能设上限（需覆盖最高热值）",
                "第 1 档为计价档，必须填写单价",
                "第 2 档下限必须等于上一档的上限",
                "第 2 档为“拒收”档，不应填写单价");
    }
}
