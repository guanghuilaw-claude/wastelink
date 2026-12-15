package com.wastelink.contract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.wastelink.common.BaseEntity;
import com.wastelink.pricing.MoistureRule;
import com.wastelink.pricing.PricingRule;
import com.wastelink.pricing.TierEmbeddable;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "contract")
public class Contract extends BaseEntity {

    @Column(name = "contract_no", nullable = false, unique = true)
    private String contractNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", nullable = false, updatable = false)
    private ContractType type;

    @Column(nullable = false)
    private String title;

    @Column(name = "waste_type")
    private String wasteType;

    @Column(name = "seller_tenant_id", nullable = false, updatable = false)
    private Long sellerTenantId;

    @Column(name = "buyer_tenant_id", nullable = false, updatable = false)
    private Long buyerTenantId;

    @Column(name = "created_by_tenant_id", nullable = false, updatable = false)
    private Long createdByTenantId;

    @Column(name = "submitted_by_tenant_id")
    private Long submittedByTenantId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "moisture_discount_threshold")
    private BigDecimal moistureDiscountThreshold;

    @Column(name = "moisture_discount_rate")
    private BigDecimal moistureDiscountRate;

    @Column(name = "moisture_reject_threshold")
    private BigDecimal moistureRejectThreshold;

    /** 未抽检车次的合格单价（元/吨）：未抽检视为合格，按此单价结算。合同提交和确认时必填。 */
    @Column(name = "unsampled_unit_price")
    private BigDecimal unsampledUnitPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContractStatus status = ContractStatus.DRAFT;

    private String remark;

    @Column(name = "activated_at")
    private OffsetDateTime activatedAt;

    @Version
    private long version;

    @ElementCollection
    @CollectionTable(name = "contract_price_tier", joinColumns = @JoinColumn(name = "contract_id"))
    @OrderColumn(name = "sort_order", nullable = false)
    private List<TierEmbeddable> tiers = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "contract_vehicle", joinColumns = @JoinColumn(name = "contract_id"))
    @Column(name = "vehicle_id")
    private Set<Long> vehicleIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "contract_driver", joinColumns = @JoinColumn(name = "contract_id"))
    @Column(name = "driver_id")
    private Set<Long> driverIds = new HashSet<>();

    protected Contract() {
    }

    public Contract(String contractNo, ContractType type, Long sellerTenantId, Long buyerTenantId,
                    Long createdByTenantId) {
        this.contractNo = contractNo;
        this.type = type;
        this.sellerTenantId = sellerTenantId;
        this.buyerTenantId = buyerTenantId;
        this.createdByTenantId = createdByTenantId;
    }

    public boolean isParty(Long tenantId) {
        return sellerTenantId.equals(tenantId) || buyerTenantId.equals(tenantId);
    }

    public Long counterpartyOf(Long tenantId) {
        return sellerTenantId.equals(tenantId) ? buyerTenantId : sellerTenantId;
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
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

    /** 任一方修改内容后回到草稿，需要重新提交给对方确认。 */
    public void markEdited() {
        status = ContractStatus.DRAFT;
        submittedByTenantId = null;
    }

    public void submit(Long byTenantId) {
        status = ContractStatus.PENDING_CONFIRM;
        submittedByTenantId = byTenantId;
    }

    public void activate() {
        status = ContractStatus.ACTIVE;
        activatedAt = OffsetDateTime.now();
    }

    public void sendBack() {
        status = ContractStatus.DRAFT;
        submittedByTenantId = null;
    }

    public void terminate() {
        status = ContractStatus.TERMINATED;
    }

    public String getContractNo() { return contractNo; }
    public ContractType getType() { return type; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getWasteType() { return wasteType; }
    public void setWasteType(String wasteType) { this.wasteType = wasteType; }
    public Long getSellerTenantId() { return sellerTenantId; }
    public Long getBuyerTenantId() { return buyerTenantId; }
    public Long getCreatedByTenantId() { return createdByTenantId; }
    public Long getSubmittedByTenantId() { return submittedByTenantId; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public ContractStatus getStatus() { return status; }
    public BigDecimal getUnsampledUnitPrice() { return unsampledUnitPrice; }
    public void setUnsampledUnitPrice(BigDecimal unsampledUnitPrice) { this.unsampledUnitPrice = unsampledUnitPrice; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public OffsetDateTime getActivatedAt() { return activatedAt; }
    public long getVersion() { return version; }
    public Set<Long> getVehicleIds() { return vehicleIds; }
    public Set<Long> getDriverIds() { return driverIds; }
}
