package com.wastelink.settlement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.wastelink.pricing.PriceQuote;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class SettlementDtos {

    private SettlementDtos() {
    }

    public record GenerateRequest(@NotNull(message = "请选择合同") Long contractId,
                                  @NotNull(message = "请填写结算开始日期") LocalDate periodStart,
                                  @NotNull(message = "请填写结算结束日期") LocalDate periodEnd,
                                  @Size(max = 512) String remark) {
    }

    /** 人工填价。改动按规则算出的价格时必须填写原因。 */
    public record LinePriceRequest(@NotNull(message = "请填写单价") @DecimalMin("0")
                                   @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
                                   @Size(max = 200) String reason) {
    }

    public record ReasonRequest(@NotBlank(message = "请填写原因") @Size(max = 512) String reason) {
    }

    /** 生成时未纳入的地磅单及原因。 */
    public record SkippedWeighbill(Long weighbillId, String billNo, String reason) {
    }

    public record LineView(Long id, Long weighbillId, String billNo, String plateNo, OffsetDateTime weighedAt,
                           BigDecimal netTon, PricingBasis basis, String basisLabel, Long inspectionReportId,
                           Integer lhvKcal, BigDecimal moisturePct, PriceQuote.Outcome outcome, String outcomeLabel,
                           BigDecimal basePrice, BigDecimal discountRate, BigDecimal unitPrice, BigDecimal amount,
                           boolean manualPrice, String note) {
    }

    public record LogView(OffsetDateTime at, String tenantName, String userName, String action, String actionLabel,
                          String detail) {
    }

    public record SettlementView(Long id, String settlementNo, Long contractId, String contractNo,
                                 String contractTypeLabel, Long sellerTenantId, String sellerName,
                                 Long buyerTenantId, String buyerName, LocalDate periodStart, LocalDate periodEnd,
                                 BigDecimal totalNetTon, BigDecimal rejectedNetTon, BigDecimal totalAmount,
                                 SettlementStatus status, String statusLabel, OffsetDateTime sellerConfirmedAt,
                                 OffsetDateTime buyerConfirmedAt, long linesNeedingPrice, String remark,
                                 boolean everConfirmed, int amendmentCount, Long amendmentRequestedByTenantId,
                                 String amendmentReason, boolean canCancel, OffsetDateTime createdAt,
                                 List<LineView> lines, List<SkippedWeighbill> skipped, List<LogView> logs) {
    }

    public record SettlementSummary(Long id, String settlementNo, Long contractId, String contractNo,
                                    String sellerName, String buyerName, LocalDate periodStart, LocalDate periodEnd,
                                    BigDecimal totalNetTon, BigDecimal totalAmount, SettlementStatus status,
                                    String statusLabel, boolean awaitingMyAction) {
    }

    static String outcomeLabel(PriceQuote.Outcome o) {
        return switch (o) {
            case PRICED -> "计价";
            case REJECTED -> "拒收";
            case NEEDS_PRICE -> "待定价";
        };
    }
}
