package com.wastelink.pricing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.wastelink.common.BaseEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

/** 平台价格模板。签供货合同时自动带入默认模板。 */
@Entity
@Table(name = "price_template")
public class PriceTemplate extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_default", nullable = false)
    private boolean defaultTemplate;

    @Column(name = "moisture_discount_threshold")
    private BigDecimal moistureDiscountThreshold;

    @Column(name = "moisture_discount_rate")
    private BigDecimal moistureDiscountRate;

    @Column(name = "moisture_reject_threshold")
    private BigDecimal moistureRejectThreshold;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "price_template_tier", joinColumns = @JoinColumn(name = "template_id"))
    @OrderColumn(name = "sort_order", nullable = false)
    private List<TierEmbeddable> tiers = new ArrayList<>();

    protected PriceTemplate() {
    }

    public PricingRule toRule() {
        return new PricingRule(tiers.stream().map(TierEmbeddable::toTier).toList(),
                new MoistureRule(moistureDiscountThreshold, moistureDiscountRate, moistureRejectThreshold));
    }

    public void applyRule(PricingRule rule) {
        tiers.clear();
        rule.tiers().forEach(t -> tiers.add(new TierEmbeddable(t)));
        moistureDiscountThreshold = rule.moisture().discountThreshold();
        moistureDiscountRate = rule.moisture().discountRate();
        moistureRejectThreshold = rule.moisture().rejectThreshold();
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isDefaultTemplate() { return defaultTemplate; }
}
