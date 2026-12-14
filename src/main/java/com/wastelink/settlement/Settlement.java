package com.wastelink.settlement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import com.wastelink.common.BaseEntity;
import com.wastelink.pricing.PriceQuote;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "settlement")
public class Settlement extends BaseEntity {

    @Column(name = "settlement_no", nullable = false, unique = true)
    private String settlementNo;

    @Column(name = "contract_id", nullable = false, updatable = false)
    private Long contractId;

    @Column(name = "seller_tenant_id", nullable = false, updatable = false)
    private Long sellerTenantId;

    @Column(name = "buyer_tenant_id", nullable = false, updatable = false)
    private Long buyerTenantId;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "total_net_ton", nullable = false)
    private BigDecimal totalNetTon = BigDecimal.ZERO;

    @Column(name = "rejected_net_ton", nullable = false)
    private BigDecimal rejectedNetTon = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SettlementStatus status = SettlementStatus.DRAFT;

    @Column(name = "seller_confirmed_at")
    private OffsetDateTime sellerConfirmedAt;

    @Column(name = "seller_confirmed_by")
    private Long sellerConfirmedBy;

    @Column(name = "buyer_confirmed_at")
    private OffsetDateTime buyerConfirmedAt;

    @Column(name = "buyer_confirmed_by")
    private Long buyerConfirmedBy;

    @Column(name = "created_by_tenant_id", nullable = false, updatable = false)
    private Long createdByTenantId;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    private String remark;

    /** 曾经双方确认过：此后不能作废，只能经双方同意后修改。 */
    @Column(name = "ever_confirmed", nullable = false)
    private boolean everConfirmed;

    @Column(name = "amendment_requested_by_tenant_id")
    private Long amendmentRequestedByTenantId;

    @Column(name = "amendment_reason")
    private String amendmentReason;

    @Column(name = "amendment_count", nullable = false)
    private int amendmentCount;

    @Version
    private long version;

    @OneToMany(mappedBy = "settlement", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<SettlementLine> lines = new ArrayList<>();

    protected Settlement() {
    }

    public Settlement(String settlementNo, Long contractId, Long sellerTenantId, Long buyerTenantId,
                      LocalDate periodStart, LocalDate periodEnd, Long createdByTenantId, Long createdByUserId) {
        this.settlementNo = settlementNo;
        this.contractId = contractId;
        this.sellerTenantId = sellerTenantId;
        this.buyerTenantId = buyerTenantId;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.createdByTenantId = createdByTenantId;
        this.createdByUserId = createdByUserId;
    }

    public void recalculate() {
        BigDecimal priced = BigDecimal.ZERO;
        BigDecimal rejected = BigDecimal.ZERO;
        BigDecimal amount = BigDecimal.ZERO;
        for (SettlementLine l : lines) {
            if (l.getOutcome() == PriceQuote.Outcome.REJECTED) {
                rejected = rejected.add(l.getNetTon());
            } else {
                priced = priced.add(l.getNetTon());
                if (l.getAmount() != null) {
                    amount = amount.add(l.getAmount());
                }
            }
        }
        totalNetTon = priced;
        rejectedNetTon = rejected;
        totalAmount = amount;
    }

    public long linesNeedingPrice() {
        return lines.stream().filter(l -> l.getOutcome() == PriceQuote.Outcome.NEEDS_PRICE).count();
    }

    public boolean isParty(Long tenantId) {
        return sellerTenantId.equals(tenantId) || buyerTenantId.equals(tenantId);
    }

    public void submit() {
        status = SettlementStatus.PENDING_CONFIRM;
    }

    public void confirmBy(Long tenantId, Long userId) {
        OffsetDateTime now = OffsetDateTime.now();
        if (sellerTenantId.equals(tenantId)) {
            sellerConfirmedAt = now;
            sellerConfirmedBy = userId;
        } else {
            buyerConfirmedAt = now;
            buyerConfirmedBy = userId;
        }
        if (sellerConfirmedAt != null && buyerConfirmedAt != null) {
            status = SettlementStatus.CONFIRMED;
            everConfirmed = true;
            amendmentRequestedByTenantId = null;
            amendmentReason = null;
        }
    }

    public boolean confirmedBy(Long tenantId) {
        return sellerTenantId.equals(tenantId) ? sellerConfirmedAt != null : buyerConfirmedAt != null;
    }

    /** 退回草稿：清空双方确认。 */
    public void backToDraft() {
        status = SettlementStatus.DRAFT;
        sellerConfirmedAt = null;
        sellerConfirmedBy = null;
        buyerConfirmedAt = null;
        buyerConfirmedBy = null;
    }

    public void requestAmendment(Long tenantId, String reason) {
        status = SettlementStatus.AMENDMENT_REQUESTED;
        amendmentRequestedByTenantId = tenantId;
        amendmentReason = reason;
    }

    /** 对方同意修改：回到草稿，清空双方确认，修改后需双方重新确认。 */
    public void approveAmendment() {
        amendmentCount++;
        backToDraft();
    }

    /** 对方不同意或申请方撤回：恢复为已确认，原确认记录不变。 */
    public void closeAmendment() {
        status = SettlementStatus.CONFIRMED;
        amendmentRequestedByTenantId = null;
        amendmentReason = null;
    }

    public void cancel() {
        status = SettlementStatus.CANCELLED;
        lines.forEach(SettlementLine::deactivate);
    }

    public String getSettlementNo() { return settlementNo; }
    public Long getContractId() { return contractId; }
    public Long getSellerTenantId() { return sellerTenantId; }
    public Long getBuyerTenantId() { return buyerTenantId; }
    public LocalDate getPeriodStart() { return periodStart; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public BigDecimal getTotalNetTon() { return totalNetTon; }
    public BigDecimal getRejectedNetTon() { return rejectedNetTon; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public SettlementStatus getStatus() { return status; }
    public OffsetDateTime getSellerConfirmedAt() { return sellerConfirmedAt; }
    public OffsetDateTime getBuyerConfirmedAt() { return buyerConfirmedAt; }
    public Long getCreatedByTenantId() { return createdByTenantId; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public long getVersion() { return version; }
    public boolean isEverConfirmed() { return everConfirmed; }
    public Long getAmendmentRequestedByTenantId() { return amendmentRequestedByTenantId; }
    public String getAmendmentReason() { return amendmentReason; }
    public int getAmendmentCount() { return amendmentCount; }
    public List<SettlementLine> getLines() { return lines; }
}
