package com.wastelink.weighbridge;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public final class TicketDtos {
    private TicketDtos() {
    }

    /** 重量单位：吨，最多 3 位小数。过磅时间按北京时间。 */
    public record TicketRequest(
            @NotBlank(message = "磅单号不能为空") @Size(max = 60) String ticketNo,
            @NotNull(message = "请选择供货合同") Long contractId,
            @NotBlank(message = "车牌号不能为空") @Size(max = 20) String plateNo,
            @Size(max = 50) String driverName,
            @NotNull @DecimalMin(value = "0", inclusive = false, message = "毛重必须大于 0") BigDecimal grossWeight,
            @NotNull @DecimalMin(value = "0", message = "皮重不能为负") BigDecimal tareWeight,
            @NotNull(message = "过磅时间不能为空") LocalDateTime weighedAt,
            @Size(max = 500) String remark) {
    }

    public record SourceContractRequest(Long sourceContractId) {
    }

    public record TicketView(Long id, String ticketNo, Long contractId, String contractNo, Long sourceContractId,
                             String plateNo, String driverName, Long vehicleId, Long driverId,
                             BigDecimal grossWeight, BigDecimal tareWeight, BigDecimal netWeight, Instant weighedAt,
                             Long qualityReportId, Integer calorificValue, BigDecimal moisture, String reportStatus,
                             String remark) {
    }

    public record ImportError(int line, String message) {
    }

    public record ImportResult(int imported, List<ImportError> errors) {
    }
}
