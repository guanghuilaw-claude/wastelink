package com.wastelink.settlement;

import java.math.BigDecimal;

import com.wastelink.pricing.PriceQuote;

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

    @Column(name = "net_ton", nullable = false)
    private BigDecimal netTon;

    @Column(name = "lhv_kcal", nullable = false)
    private Integer lhvKcal;

    @Column(name = "moisture_pct", nullable = false)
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

    public SettlementLine(Settlement settlement, Long weighbillId, Long contractId, BigDecimal netTon, int lhvKcal,
                          BigDecimal moisturePct, PriceQuote quote, BigDecimal amount) {
        this.settlement = settlement;
        this.weighbillId = weighbillId;
        this.contractId = contractId;
        this.netTon = netTon;
        this.lhvKcal = lhvKcal;
        this.moisturePct = moisturePct;
        this.outcome = quote.outcome();
        this.basePrice = quote.basePrice();
        this.discountRate = quote.discountRate();
        this.unitPrice = quote.unitPrice();
        this.amount = amount;
        this.note = quote.note();
    }

    /** 议定档人工填价：填写的是最终单价，不再叠加含水率降价。 */
    public void setManualPrice(BigDecimal unitPrice, BigDecimal amount, String note) {
        this.outcome = PriceQuote.Outcome.PRICED;
        this.unitPrice = unitPrice;
        this.amount = amount;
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
