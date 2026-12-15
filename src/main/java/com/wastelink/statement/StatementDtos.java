package com.wastelink.statement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class StatementDtos {
    private StatementDtos() {
    }

    public record GenerateRequest(@NotNull(message = "请选择合同") Long contractId,
                                  @NotNull(message = "请选择开始日期") LocalDate periodStart,
                                  @NotNull(message = "请选择截止日期") LocalDate periodEnd,
                                  @Size(max = 500) String remark) {
    }

    public record DisputeRequest(@NotBlank(message = "请写明异议") @Size(max = 500) String reason) {
    }

    public record LineView(String ticketNo, String plateNo, Instant weighedAt, BigDecimal netWeight, boolean settled,
                           String settlementNo, String tierLabel, BigDecimal unitPrice, BigDecimal amount) {
    }

    public record LogView(Long id, StatementLog.Action action, String actionLabel, String tenantName, String operator,
                          String detail, String reason, Instant createdAt) {
    }

    public record StatementView(Long id, String statementNo, Long contractId, String contractNo, String contractName,
                                Long sellerTenantId, String sellerName, Long buyerTenantId, String buyerName,
                                String createdByName, boolean createdByMe,
                                LocalDate periodStart, LocalDate periodEnd,
                                int ticketCount, BigDecimal totalNetWeight,
                                int settledCount, BigDecimal settledWeight, BigDecimal settledAmount,
                                int unsettledCount, BigDecimal unsettledWeight,
                                Statement.Status status, String statusLabel,
                                Instant sellerConfirmedAt, Instant buyerConfirmedAt,
                                boolean awaitingMyConfirmation, String disputeReason, String remark,
                                Instant createdAt, List<LineView> lines) {
    }
}
