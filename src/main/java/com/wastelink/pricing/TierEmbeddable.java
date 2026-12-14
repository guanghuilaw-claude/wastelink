package com.wastelink.pricing;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** 持久化用的热值档位（模板和合同共用）。 */
@Embeddable
public class TierEmbeddable {

    @Column(name = "min_kcal")
    private Integer minKcal;

    @Column(name = "max_kcal")
    private Integer maxKcal;

    @Enumerated(EnumType.STRING)
    @Column(name = "tier_type", nullable = false)
    private TierType type;

    @Column(name = "price")
    private BigDecimal price;

    protected TierEmbeddable() {
    }

    public TierEmbeddable(PriceTier t) {
        this.minKcal = t.minKcal();
        this.maxKcal = t.maxKcal();
        this.type = t.type();
        this.price = t.price();
    }

    public PriceTier toTier() {
        return new PriceTier(minKcal, maxKcal, type, price);
    }
}
