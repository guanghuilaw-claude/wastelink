package com.wastelink.pricing;

import com.wastelink.common.BizException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 覆盖需求文档 v2.0 第 6 节的默认规则。 */
class PricingEngineTest {

    /** 与 V1__init.sql 中的平台默认模板一致 */
    static final PricingRules DEFAULT = new PricingRules(List.of(
            new PriceTier(0, 2200, null, true),
            new PriceTier(2200, 2500, bd("50"), false),
            new PriceTier(2500, 3000, bd("60"), false),
            new PriceTier(3000, 4000, bd("80"), false),
            new PriceTier(4000, 5000, bd("90"), false),
            new PriceTier(5000, null, null, false)),
            bd("46"), bd("0.10"), bd("60"));

    static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }

    @ParameterizedTest(name = "{0} 大卡 → {1}")
    @CsvSource({
            "2200, 50.00",
            "2499, 50.00",
            "2500, 60.00",   // 分界值归高一档
            "2999, 60.00",
            "3000, 80.00",
            "4000, 90.00",
            "4999, 90.00",
    })
    void 热值落档_分界值归高一档(int calorific, String expectedUnit) {
        Quote q = PricingEngine.quote(DEFAULT, calorific, bd("40"), bd("10"));
        assertThat(q.result()).isEqualTo(Quote.Result.PRICED);
        assertThat(q.unitPrice()).isEqualByComparingTo(expectedUnit);
        assertThat(q.amount()).isEqualByComparingTo(new BigDecimal(expectedUnit).multiply(bd("10")));
    }

    @Test
    void 低于2200拒收() {
        Quote q = PricingEngine.quote(DEFAULT, 2199, bd("40"), bd("10"));
        assertThat(q.result()).isEqualTo(Quote.Result.REJECTED);
        assertThat(q.amount()).isEqualByComparingTo("0");
    }

    @Test
    void 正好5000大卡归双方议定档() {
        Quote q = PricingEngine.quote(DEFAULT, 5000, bd("40"), bd("10"));
        assertThat(q.result()).isEqualTo(Quote.Result.NEGOTIATION);
        assertThat(q.tierLabel()).isEqualTo("5000 及以上");
        assertThat(q.unitPrice()).isNull();
    }

    @Test
    void 含水率正好46不降价() {
        Quote q = PricingEngine.quote(DEFAULT, 2600, bd("46.00"), bd("1"));
        assertThat(q.deductionRate()).isEqualByComparingTo("0");
        assertThat(q.unitPrice()).isEqualByComparingTo("60.00");
    }

    @Test
    void 含水率超过46降价10个百分比() {
        Quote q = PricingEngine.quote(DEFAULT, 2600, bd("46.01"), bd("12.345"));
        assertThat(q.deductionRate()).isEqualByComparingTo("0.10");
        assertThat(q.unitPrice()).isEqualByComparingTo("54.00");
        // 54 × 12.345 = 666.63
        assertThat(q.amount()).isEqualByComparingTo("666.63");
        assertThat(q.note()).contains("降价 10%");
    }

    @Test
    void 含水率正好60不拒收_超过60拒收() {
        assertThat(PricingEngine.quote(DEFAULT, 3500, bd("60"), bd("1")).result()).isEqualTo(Quote.Result.PRICED);
        Quote q = PricingEngine.quote(DEFAULT, 3500, bd("60.01"), bd("1"));
        assertThat(q.result()).isEqualTo(Quote.Result.REJECTED);
        assertThat(q.note()).contains("拒收");
    }

    @Test
    void 合同可调整降价比例() {
        PricingRules custom = new PricingRules(DEFAULT.tiers(), bd("46"), bd("0.15"), bd("60"));
        Quote q = PricingEngine.quote(custom, 3500, bd("50"), bd("1"));
        assertThat(q.unitPrice()).isEqualByComparingTo("68.00");
    }

    @Test
    void 议定价按含水率扣减后计价() {
        Quote q = PricingEngine.quote(DEFAULT, 5200, bd("50"), bd("10"));
        Quote priced = PricingEngine.quoteNegotiated(q, bd("100"), bd("10"));
        assertThat(priced.result()).isEqualTo(Quote.Result.PRICED);
        assertThat(priced.unitPrice()).isEqualByComparingTo("90.00");
        assertThat(priced.amount()).isEqualByComparingTo("900.00");
    }

    @Test
    void 校验档位_必须连续且最后一档无上限() {
        assertThat(PricingEngine.normalize(DEFAULT.tiers())).hasSize(6);
        assertThatThrownBy(() -> PricingEngine.normalize(List.of(
                new PriceTier(0, 2200, null, true),
                new PriceTier(2300, null, bd("50"), false))))
                .isInstanceOf(BizException.class).hasMessageContaining("不连续");
        assertThatThrownBy(() -> PricingEngine.normalize(List.of(new PriceTier(0, 2200, null, true))))
                .isInstanceOf(BizException.class).hasMessageContaining("不设上限");
        assertThatThrownBy(() -> PricingEngine.normalize(List.of(new PriceTier(100, null, bd("1"), false))))
                .isInstanceOf(BizException.class).hasMessageContaining("从 0");
        assertThatThrownBy(() -> PricingEngine.normalize(List.of(new PriceTier(0, null, bd("1"), true))))
                .isInstanceOf(BizException.class).hasMessageContaining("拒收档位");
    }

    @Test
    void 校验_拒收线不能低于降价线() {
        assertThatThrownBy(() -> PricingEngine.validate(new PricingRules(DEFAULT.tiers(), bd("50"), bd("0.1"), bd("40"))))
                .isInstanceOf(BizException.class);
    }

    @Test
    void 未抽检_视为合格_按合同合格单价且不扣含水率() {
        Quote q = PricingEngine.quoteUnsampled(bd("55"), bd("12.345"));
        assertThat(q.result()).isEqualTo(Quote.Result.PRICED);
        assertThat(q.tierLabel()).isEqualTo("未抽检");
        assertThat(q.deductionRate()).isEqualByComparingTo("0");
        assertThat(q.unitPrice()).isEqualByComparingTo("55.00");
        assertThat(q.amount()).isEqualByComparingTo("678.98");   // 55 × 12.345 = 678.975 → 678.98
        assertThat(q.note()).isEqualTo("未抽检，视为合格，按合格单价计价");
        assertThat(PricingEngine.isManual(q)).isFalse();
    }

    @Test
    void 未抽检_早先合同未填合格单价则待人工定价() {
        Quote q = PricingEngine.quoteUnsampled(null, bd("10"));
        assertThat(q.result()).isEqualTo(Quote.Result.NEGOTIATION);
        assertThat(q.amount()).isEqualByComparingTo("0");
        Quote priced = PricingEngine.quoteNegotiated(q, bd("40"), bd("10"));
        assertThat(priced.result()).isEqualTo(Quote.Result.PRICED);
        assertThat(priced.unitPrice()).isEqualByComparingTo("40.00");
        assertThat(priced.amount()).isEqualByComparingTo("400.00");
        assertThat(priced.note()).isEqualTo("未抽检，人工定价");
        assertThat(PricingEngine.isManual(priced)).isTrue();
    }
}
