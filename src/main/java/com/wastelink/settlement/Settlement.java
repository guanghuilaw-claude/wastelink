package com.wastelink.settlement;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "settlement")
@Getter
@Setter
public class Settlement extends BaseEntity {
    public enum Status {
        PENDING("待确认"), CONFIRMED("已确认"), CANCELLED("已作废");
        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private String settlementNo;
    private Long contractId;
    private Long sellerTenantId;
    private Long buyerTenantId;
    private Long createdByTenantId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private BigDecimal totalNetWeight;
    private BigDecimal settledWeight;
    private BigDecimal totalAmount;
    @Enumerated(EnumType.STRING)
    private Status status;
    private boolean sellerConfirmed;
    private boolean buyerConfirmed;
    private String remark;
    /** 曾经双方确认过：之后只能走修改申请，不能作废 */
    private boolean confirmedOnce;
    /** 内容版本：改价、同意修改时加 1，确认时核对 */
    private int revision;
    private Long changeRequestedByTenantId;
    private String changeReason;
    private java.time.Instant changeRequestedAt;

    @OneToMany(mappedBy = "settlement", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("id")
    private List<SettlementItem> items = new ArrayList<>();

    public boolean isParty(Long tenantId) {
        return tenantId != null && (tenantId.equals(sellerTenantId) || tenantId.equals(buyerTenantId));
    }

    public boolean hasOpenChangeRequest() {
        return changeRequestedByTenantId != null;
    }

    public void clearChangeRequest() {
        changeRequestedByTenantId = null;
        changeReason = null;
        changeRequestedAt = null;
    }

    public boolean hasNegotiation() {
        return items.stream().anyMatch(i -> i.getResult() == com.wastelink.pricing.Quote.Result.NEGOTIATION);
    }

    public void recalcTotals() {
        totalNetWeight = items.stream().map(SettlementItem::getNetWeight).reduce(BigDecimal.ZERO, BigDecimal::add);
        settledWeight = items.stream().filter(i -> i.getResult() == com.wastelink.pricing.Quote.Result.PRICED)
                .map(SettlementItem::getNetWeight).reduce(BigDecimal.ZERO, BigDecimal::add);
        totalAmount = items.stream().map(SettlementItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 某一方生成或修改了结算单：该方视为已确认（存在待议价明细时除外），另一方需重新确认。 */
    public void markEditedBy(Long tenantId) {
        boolean canConfirm = !hasNegotiation();
        sellerConfirmed = canConfirm && tenantId.equals(sellerTenantId);
        buyerConfirmed = canConfirm && tenantId.equals(buyerTenantId);
    }
}
