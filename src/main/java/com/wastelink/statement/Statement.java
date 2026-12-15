package com.wastelink.statement;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.CascadeType;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 对账单：一份合同在一段时间内的往来明细和合计，由合同对方在线确认，确认后锁定。 */
@Entity
@Table(name = "statement")
@Getter
@Setter
public class Statement extends BaseEntity {
    public enum Status {
        PENDING("待对方确认"), CONFIRMED("已确认"), DISPUTED("对方有异议"), CANCELLED("已撤回");
        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private String statementNo;
    private Long contractId;
    private Long sellerTenantId;
    private Long buyerTenantId;
    private Long createdByTenantId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private int ticketCount;
    private BigDecimal totalNetWeight;
    private int settledCount;
    private BigDecimal settledWeight;
    private BigDecimal settledAmount;
    private int unsettledCount;
    private BigDecimal unsettledWeight;
    @Enumerated(EnumType.STRING)
    private Status status;
    private Instant sellerConfirmedAt;
    private Instant buyerConfirmedAt;
    private String disputeReason;
    private String remark;

    @OneToMany(cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
    @JoinColumn(name = "statement_id", nullable = false, updatable = false)
    @OrderBy("weighedAt, id")
    private List<StatementLine> lines = new ArrayList<>();

    public boolean isParty(Long tenantId) {
        return tenantId != null && (tenantId.equals(sellerTenantId) || tenantId.equals(buyerTenantId));
    }

    /** 合同对方：不是生成这张对账单的一方 */
    public Long counterpartyOf(Long tenantId) {
        return tenantId.equals(sellerTenantId) ? buyerTenantId : sellerTenantId;
    }
}
