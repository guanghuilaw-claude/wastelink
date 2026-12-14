package com.wastelink.contract;

import com.wastelink.pricing.PriceTier;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "contract_price_tier")
@Getter
@Setter
public class ContractTierRow {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Integer minCalorific;
    private Integer maxCalorific;
    private BigDecimal unitPrice;
    private boolean rejected;
    private int sortOrder;

    static ContractTierRow of(PriceTier t, int order) {
        ContractTierRow r = new ContractTierRow();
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
