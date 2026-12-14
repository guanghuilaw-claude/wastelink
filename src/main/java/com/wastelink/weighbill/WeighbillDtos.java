package com.wastelink.weighbill;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class WeighbillDtos {

    private WeighbillDtos() {
    }

    public record WeighbillRequest(
            @NotNull(message = "请选择供货合同") Long supplyContractId,
            @NotBlank(message = "请填写磅单号") @Size(max = 64) String billNo,
            @NotBlank(message = "请填写车牌号") @Size(max = 16) String plateNo,
            @Size(max = 32) String driverName,
            @NotNull(message = "请填写毛重") @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal grossTon,
            @NotNull(message = "请填写皮重") @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal tareTon,
            @NotNull(message = "请填写过磅时间") OffsetDateTime weighedAt,
            @Size(max = 256) String remark) {
    }

    public record LinkPurchaseRequest(@NotEmpty Set<Long> weighbillIds, Long purchaseContractId) {
    }

    public record ContractRef(Long id, String contractNo) {
    }

    public record WeighbillView(Long id, String billNo, String plateNo, String driverName, BigDecimal grossTon,
                                BigDecimal tareTon, BigDecimal netTon, OffsetDateTime weighedAt,
                                ContractRef supplyContract, ContractRef purchaseContract, Long inspectionReportId,
                                boolean settled, String remark) {
    }

    public record ImportError(int row, String message) {
    }

    public record ImportResult(int imported, List<ImportError> errors) {
    }
}
