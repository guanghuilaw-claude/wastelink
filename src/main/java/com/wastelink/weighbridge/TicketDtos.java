package com.wastelink.weighbridge;

import jakarta.validation.constraints.DecimalMax;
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
            @NotBlank(message = "磅单号不能为空") @Size(max = 60, message = "磅单号最多 60 个字") String ticketNo,
            @NotNull(message = "请选择供货合同") Long contractId,
            @NotBlank(message = "车牌号不能为空") @Size(max = 20, message = "车牌号最多 20 个字") String plateNo,
            @Size(max = 50, message = "司机姓名最多 50 个字") String driverName,
            @NotNull @DecimalMin(value = "0", inclusive = false, message = "毛重必须大于 0")
            @DecimalMax(value = "999999", message = "毛重数值过大") BigDecimal grossWeight,
            @NotNull @DecimalMin(value = "0", message = "皮重不能为负")
            @DecimalMax(value = "999999", message = "皮重数值过大") BigDecimal tareWeight,
            @NotNull(message = "过磅时间不能为空") LocalDateTime weighedAt,
            @Size(max = 500, message = "备注最多 500 个字") String remark) {
    }

    public record SourceContractRequest(Long sourceContractId) {
    }

    /**
     * 只含本企业这一层的合同：contractId 是本企业卖料（焚烧厂为收料）的合同，sourceContractId 是本企业买料的合同。
     * 没有分配给当前账号的合同不给编号。
     */
    public record TicketView(Long id, String ticketNo, Long contractId, String contractNo,
                             Long sourceContractId, String sourceContractNo,
                             String plateNo, String driverName, Long vehicleId, Long driverId,
                             BigDecimal grossWeight, BigDecimal tareWeight, BigDecimal netWeight, Instant weighedAt,
                             Long qualityReportId, Integer calorificValue, BigDecimal moisture, String reportStatus,
                             String remark,
                             /** 按未抽检计价、且本企业可见的结算单号 */
                             List<String> unsampledSettlementNos) {
    }

    /** netWeight：全部查询结果（不只本页）的净重合计 */
    public record TicketPage(List<TicketView> items, long total, int page, int size, BigDecimal netWeight) {
    }

    public record ImportError(int line, String message) {
    }

    public record ImportResult(int imported, List<ImportError> errors) {
    }
}
