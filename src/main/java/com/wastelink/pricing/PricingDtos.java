package com.wastelink.pricing;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public final class PricingDtos {

    private PricingDtos() {
    }

    public record TierDto(Integer minKcal, Integer maxKcal, @NotNull TierType type, BigDecimal price,
                          String typeLabel, String rangeLabel) {

        public static TierDto of(PriceTier t) {
            return new TierDto(t.minKcal(), t.maxKcal(), t.type(), t.price(), t.type().label(), t.rangeLabel());
        }

        public PriceTier toTier() {
            return new PriceTier(minKcal, maxKcal, type, price);
        }
    }

    /**
     * 定价规则（模板与合同共用）。含水率字段单位：%；降价比例 0.10 表示降 10%。
     */
    public record RuleDto(@NotEmpty(message = "至少需要一个热值档位") List<@Valid TierDto> tiers,
                          @DecimalMin("0") @DecimalMax("100") BigDecimal moistureDiscountThreshold,
                          @DecimalMin("0") @DecimalMax("1") BigDecimal moistureDiscountRate,
                          @DecimalMin("0") @DecimalMax("100") BigDecimal moistureRejectThreshold) {

        public static RuleDto of(PricingRule rule) {
            return new RuleDto(rule.tiers().stream().map(TierDto::of).toList(),
                    rule.moisture().discountThreshold(), rule.moisture().discountRate(),
                    rule.moisture().rejectThreshold());
        }

        public PricingRule toRule() {
            return new PricingRule(tiers.stream().map(TierDto::toTier).toList(),
                    new MoistureRule(moistureDiscountThreshold, moistureDiscountRate, moistureRejectThreshold));
        }
    }

    public record TemplateView(Long id, String name, RuleDto rule) {
    }

    public record UpdateTemplateRequest(@NotBlank String name, @NotNull @Valid RuleDto rule) {
    }

    /** 试算：给定热值、含水率、净重，按规则算出单价和金额。 */
    public record QuoteRequest(@NotNull Integer lhvKcal,
                               @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal moisturePct,
                               @DecimalMin("0") BigDecimal netTon) {
    }

    public record QuoteView(PriceQuote.Outcome outcome, TierDto tier, BigDecimal basePrice, BigDecimal discountRate,
                            BigDecimal unitPrice, BigDecimal amount, String note) {

        public static QuoteView of(PriceQuote q, BigDecimal netTon) {
            BigDecimal amount = q.unitPrice() != null && netTon != null ? PricingEngine.amount(netTon, q.unitPrice())
                    : null;
            return new QuoteView(q.outcome(), q.tier() == null ? null : TierDto.of(q.tier()), q.basePrice(),
                    q.discountRate(), q.unitPrice(), amount, q.note());
        }
    }
}
