package com.wastelink.pricing;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "price_template")
@Getter
@Setter
public class PriceTemplate extends BaseEntity {
    private String name;
    @Column(name = "is_default")
    private boolean defaultTemplate;
    private BigDecimal moistureThreshold;
    private BigDecimal moistureDeductionRate;
    private BigDecimal moistureRejectThreshold;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "template_id", nullable = false)
    @OrderBy("sortOrder")
    private List<TierRow> tiers = new ArrayList<>();

    public PricingRules toRules() {
        return new PricingRules(tiers.stream().map(TierRow::toTier).toList(), moistureThreshold,
                moistureDeductionRate, moistureRejectThreshold);
    }

    public void apply(PricingRules rules) {
        List<PriceTier> sorted = PricingEngine.normalize(rules.tiers());
        PricingEngine.validate(rules);
        moistureThreshold = rules.moistureThreshold();
        moistureDeductionRate = rules.moistureDeductionRate();
        moistureRejectThreshold = rules.moistureRejectThreshold();
        tiers.clear();
        for (int i = 0; i < sorted.size(); i++) {
            tiers.add(TierRow.of(sorted.get(i), i + 1));
        }
    }
}
