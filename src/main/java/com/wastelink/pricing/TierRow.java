package com.wastelink.pricing;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** 平台模板中的档位行。 */
@Entity
@Table(name = "price_template_tier")
@Getter
@Setter
public class TierRow {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Integer minCalorific;
    private Integer maxCalorific;
    private BigDecimal unitPrice;
    private boolean rejected;
    private int sortOrder;

    static TierRow of(PriceTier t, int order) {
        TierRow r = new TierRow();
        r.minCalorific = t.minCalorific();
        r.maxCalorific = t.maxCalorific();
        r.unitPrice = t.unitPrice();
        r.rejected = t.rejected();
        r.sortOrder = order;
        return r;
    }

    PriceTier toTier() {
        return new PriceTier(minCalorific, maxCalorific, unitPrice, rejected);
    }
}
