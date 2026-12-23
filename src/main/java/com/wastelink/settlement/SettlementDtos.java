package com.wastelink.settlement;

import com.wastelink.pricing.Quote;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SettlementDtos {
    private SettlementDtos() {
    }

    public record GenerateRequest(@NotNull Long contractId, @NotNull LocalDate periodStart,
                                  @NotNull LocalDate periodEnd, @Size(max = 500) String remark) {
    }

    /** reason：改动按规则算出的单价时必填 */
    public record PriceRequest(@NotNull @DecimalMin(value = "0")
                               @Digits(integer = 8, fraction = 2, message = "基准单价最多8位整数、2位小数") BigDecimal basePrice,
                               @Size(max = 500) String reason) {
    }

    public record ChangeRequestBody(@NotBlank(message = "请写明修改原因") @Size(max = 500) String reason) {
    }

    public record RejectChangeBody(@Size(max = 500) String reason) {
    }

    /** 进行中的修改申请 */
    public record ChangeRequest(String requestedBy, boolean byMe, String reason, Instant requestedAt) {
    }

    public record LogView(Long id, SettlementLog.Action action, String actionLabel, String tenantName,
                          String operator, String detail, String reason, Instant createdAt) {
    }

    public record ItemView(Long id, Long ticketId, String ticketNo, String plateNo, Instant weighedAt,
                           BigDecimal netWeight, Integer calorificValue, BigDecimal moisture, String tierLabel,
                           BigDecimal basePrice, BigDecimal deductionRate, BigDecimal unitPrice, BigDecimal amount,
                           Quote.Result result, String note) {
    }

    /** 生成时被跳过的地磅单及原因 */
    public record Skipped(String ticketNo, String reason) {
    }

    public record SettlementView(Long id, String settlementNo, Long contractId, String contractNo, String contractName,
                                 Long sellerTenantId, String sellerName, Long buyerTenantId, String buyerName,
                                 LocalDate periodStart, LocalDate periodEnd, BigDecimal totalNetWeight,
                                 BigDecimal settledWeight, BigDecimal totalAmount, Settlement.Status status,
                                 String statusLabel, boolean sellerConfirmed, boolean buyerConfirmed,
                                 boolean awaitingMyConfirmation, int negotiationCount, boolean confirmedOnce, int revision,
                                 ChangeRequest changeRequest, String remark,
                                 Instant createdAt, List<ItemView> items, List<Skipped> skipped) {
    }
}
