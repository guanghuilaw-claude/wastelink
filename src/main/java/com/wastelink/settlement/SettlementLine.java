package com.wastelink.settlement;

import java.math.BigDecimal;

import com.wastelink.pricing.PriceQuote;
import com.wastelink.pricing.PricingEngine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 结算明细：一张地磅单一行。 */
@Entity
@Table(name = "settlement_line")
public class SettlementLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id")
    private Settlement settlement;

    @Column(name = "weighbill_id", nullable = false)
    private Long weighbillId;

    @Column(name = "contract_id", nullable = false)
    private Long contractId;

    @Column(nullable = false)
    private boolean active = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PricingBasis basis;

    @Column(name = "inspection_report_id")
    private Long inspectionReportId;

    @Column(name = "net_ton", nullable = false)
    private BigDecimal netTon;

    /** 抽检时为报告值；未抽检为空 */
    @Column(name = "lhv_kcal")
    private Integer lhvKcal;

    @Column(name = "moisture_pct")
    private BigDecimal moisturePct;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PriceQuote.Outcome outcome;

    @Column(name = "base_price")
    private BigDecimal basePrice;

    @Column(name = "discount_rate")
    private BigDecimal discountRate;

    @Column(name = "unit_price")
    private BigDecimal unitPrice;

    private BigDecimal amount;

    @Column(name = "manual_price", nullable = false)
    private boolean manualPrice;

    private String note;

    protected SettlementLine() {
    }

    public SettlementLine(Settlement settlement, Long weighbillId, Long contractId) {
        this.settlement = settlement;
        this.weighbillId = weighbillId;
        this.contractId = contractId;
    }

    /**
     * 按当前磅单和检测数据计价。人工填过价的明细保留人工单价，只按新净重重算金额。
     */
    public void price(BigDecimal netTon, PricingBasis basis, Long reportId, Integer lhv, BigDecimal moisture,
                      PriceQuote quote) {
        this.netTon = netTon;
        this.basis = basis;
        this.inspectionReportId = reportId;
        this.lhvKcal = lhv;
        this.moisturePct = moisture;
        if (manualPrice) {
            this.amount = PricingEngine.amount(netTon, unitPrice);
            return;
        }
        this.outcome = quote.outcome();
        this.basePrice = quote.basePrice();
        this.discountRate = quote.discountRate();
        this.unitPrice = quote.unitPrice();
        this.amount = quote.unitPrice() == null ? null : PricingEngine.amount(netTon, quote.unitPrice());
        this.note = quote.note();
    }

    /** 人工填价：填写的是最终单价，不再叠加含水率降价。 */
    public void setManualPrice(BigDecimal unitPrice, String note) {
        this.outcome = PriceQuote.Outcome.PRICED;
        this.unitPrice = unitPrice;
        this.amount = PricingEngine.amount(netTon, unitPrice);
        this.manualPrice = true;
        this.note = note;
    }

    public void deactivate() {
        this.active = false;
    }

    public Long getId() { return id; }
    public Long getWeighbillId() { return weighbillId; }
    public Long getContractId() { return contractId; }
    public boolean isActive() { return active; }
    public PricingBasis getBasis() { return basis; }
    public Long getInspectionReportId() { return inspectionReportId; }
    public BigDecimal getNetTon() { return netTon; }
    public Integer getLhvKcal() { return lhvKcal; }
    public BigDecimal getMoisturePct() { return moisturePct; }
    public PriceQuote.Outcome getOutcome() { return outcome; }
    public BigDecimal getBasePrice() { return basePrice; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getAmount() { return amount; }
    public boolean isManualPrice() { return manualPrice; }
    public String getNote() { return note; }
}
