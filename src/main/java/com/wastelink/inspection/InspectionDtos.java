package com.wastelink.inspection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class InspectionDtos {

    private InspectionDtos() {
    }

    /** 检测报告的数据部分，与文件一起以 multipart 上传。 */
    public record ReportMeta(
            @NotNull(message = "请选择供货合同") Long contractId,
            @NotBlank(message = "请填写报告编号") @Size(max = 64) String reportNo,
            @NotBlank(message = "请填写检测机构") @Size(max = 128) String agency,
            LocalDate sampledAt,
            @NotNull(message = "请填写低位热值") @Min(0) @Max(10000) Integer lhvKcal,
            @NotNull(message = "请填写含水率") @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal moisturePct,
            Set<Long> weighbillIds) {
    }

    public record LinkRequest(@NotEmpty Set<Long> weighbillIds) {
    }

    public record RejectRequest(@NotBlank(message = "请填写驳回原因") @Size(max = 256) String reason) {
    }

    public record LinkedWeighbill(Long id, String billNo, String plateNo, BigDecimal netTon, OffsetDateTime weighedAt) {
    }

    public record ReportView(Long id, Long contractId, String contractNo, String reportNo, String agency,
                             LocalDate sampledAt, Integer lhvKcal, BigDecimal moisturePct, String fileName,
                             boolean hasFile, Long uploadedByTenantId, ReportStatus status, String statusLabel,
                             String rejectReason, OffsetDateTime confirmedAt, OffsetDateTime createdAt,
                             List<LinkedWeighbill> weighbills, boolean canConfirm) {
    }
}
