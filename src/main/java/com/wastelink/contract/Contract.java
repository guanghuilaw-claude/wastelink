package com.wastelink.contract;

import com.wastelink.common.BaseEntity;
import com.wastelink.pricing.PriceTier;
import com.wastelink.pricing.PricingEngine;
import com.wastelink.pricing.PricingRules;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "contract")
@Getter
@Setter
public class Contract extends BaseEntity {
    public enum Type {
        PURCHASE("收购合同（→ 供应链服务企业）"),
        SUPPLY("供货合同（→ 垃圾焚烧厂）");
        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Status {
        PENDING("待确认"), ACTIVE("生效中"), TERMINATED("已终止");
        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private String contractNo;
    private String name;
    @Enumerated(EnumType.STRING)
    private Type type;
    private Long sellerTenantId;
    private Long buyerTenantId;
    private Long createdByTenantId;
    private String wasteType;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal moistureThreshold;
    private BigDecimal moistureDeductionRate;
    private BigDecimal moistureRejectThreshold;
    /** 合格单价（元/吨）：未抽检车次视为合格，按此单价计价（需求 6.5）。早先签的合同可能为空 */
    private BigDecimal qualifiedPrice;
    @Enumerated(EnumType.STRING)
    private Status status;
    private boolean sellerConfirmed;
    private boolean buyerConfirmed;
    /** 条款版本：每次修改加 1，确认时核对 */
    private int termsVersion;
    private String remark;
    /** 卖方指定的默认上游收购合同，新车次自动关联；只给卖方看 */
    private Long defaultUpstreamId;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "contract_id", nullable = false)
    @OrderBy("sortOrder")
    private List<ContractTierRow> tiers = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "contract_vehicle", joinColumns = @JoinColumn(name = "contract_id"))
    @Column(name = "vehicle_id")
    private Set<Long> vehicleIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "contract_driver", joinColumns = @JoinColumn(name = "contract_id"))
    @Column(name = "driver_id")
    private Set<Long> driverIds = new HashSet<>();

    public boolean isParty(Long tenantId) {
        return tenantId != null && (tenantId.equals(sellerTenantId) || tenantId.equals(buyerTenantId));
    }

    public Long counterpartyOf(Long tenantId) {
        return tenantId.equals(sellerTenantId) ? buyerTenantId : sellerTenantId;
    }

    public PricingRules toRules() {
        return new PricingRules(tiers.stream().map(ContractTierRow::toTier).toList(), moistureThreshold,
                moistureDeductionRate, moistureRejectThreshold);
    }

    public void applyRules(PricingRules rules) {
        PricingEngine.validate(rules);
        List<PriceTier> sorted = PricingEngine.normalize(rules.tiers());
        moistureThreshold = rules.moistureThreshold();
        moistureDeductionRate = rules.moistureDeductionRate();
        moistureRejectThreshold = rules.moistureRejectThreshold();
        tiers.clear();
        for (int i = 0; i < sorted.size(); i++) {
            tiers.add(ContractTierRow.of(sorted.get(i), i + 1));
        }
    }

    /** 某一方修改了合同：修改方视为已确认，另一方需重新确认。 */
    public void markEditedBy(Long tenantId) {
        status = Status.PENDING;
        sellerConfirmed = tenantId.equals(sellerTenantId);
        buyerConfirmed = tenantId.equals(buyerTenantId);
    }

    public boolean coversDate(LocalDate d) {
        return !d.isBefore(startDate) && !d.isAfter(endDate);
    }
}
