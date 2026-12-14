package com.wastelink.settlement;

import com.wastelink.pricing.Quote;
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
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** 结算明细：一张地磅单一行，保存计价时的热值、含水率和单价快照。 */
@Entity
@Table(name = "settlement_item")
@Getter
@Setter
public class SettlementItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id")
    private Settlement settlement;
    private Long ticketId;
    private Long contractId;
    private BigDecimal netWeight;
    private Integer calorificValue;
    private BigDecimal moisture;
    private String tierLabel;
    private BigDecimal basePrice;
    private BigDecimal deductionRate;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private Quote.Result result;
    private String note;
    private boolean active = true;

    void apply(Quote q) {
        tierLabel = q.tierLabel();
        basePrice = q.basePrice();
        deductionRate = q.deductionRate();
        unitPrice = q.unitPrice();
        amount = q.amount();
        result = q.result();
        note = q.note();
    }

    Quote toQuote() {
        return new Quote(result, tierLabel, basePrice, deductionRate, unitPrice, amount, note);
    }
}
