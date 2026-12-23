package com.wastelink.quality;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public final class ReportDtos {
    private ReportDtos() {
    }

    public record ReportRequest(
            @NotBlank(message = "报告编号不能为空") @Size(max = 60) String reportNo,
            @NotNull(message = "请选择供货合同") Long contractId,
            @NotBlank(message = "检测机构不能为空") @Size(max = 200) String labName,
            LocalDate sampledOn,
            @NotNull(message = "报告日期不能为空") LocalDate reportedOn,
            @NotNull(message = "低位热值不能为空") @Min(0) Integer calorificValue,
            @NotNull(message = "含水率不能为空") @DecimalMin("0") @DecimalMax("100") BigDecimal moisture,
            /** 本报告对应的地磅单 */
            Set<Long> ticketIds,
            @Size(max = 500) String remark) {
    }

    public record LinkRequest(@NotNull Set<Long> ticketIds) {
    }

    /** revision：确认时须带上页面上看到的版本；退回不需要 */
    public record ReviewRequest(boolean approve, @Size(max = 500) String remark, Integer revision) {
    }

    public record ReportView(Long id, String reportNo, Long contractId, Long uploadedByTenantId, String labName,
                             LocalDate sampledOn, LocalDate reportedOn, Integer calorificValue, BigDecimal moisture,
                             String fileName, boolean hasFile, QualityReport.Status status, String statusLabel,
                             Instant confirmedAt, String remark, List<String> ticketNos, int revision, Instant createdAt,
                             /** 本报告的车次里，已按未抽检结算的（结算单金额未按本报告计价） */
                             List<SettledTicket> settledUnsampled) {
    }

    /** 首页待办里的一行 */
    public record PendingView(Long id, Long contractId, String contractName, String reportNo, String labName,
                              Integer calorificValue, BigDecimal moisture, LocalDate reportedOn, int ticketCount) {
    }

    public record SettledTicket(String ticketNo, String settlementNo) {
    }
}
