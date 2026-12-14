package com.wastelink.weighbridge;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** 地磅单（焚烧厂出具）。重量单位：吨。 */
@Entity
@Table(name = "weighbridge_ticket")
@Getter
@Setter
public class WeighbridgeTicket extends BaseEntity {
    private String ticketNo;
    /** 供货合同（供应链服务企业 → 焚烧厂） */
    private Long contractId;
    /** 对应的收购合同（供应端 → 供应链服务企业），由供应链服务企业关联 */
    private Long sourceContractId;
    private Long incineratorTenantId;
    private String plateNo;
    private String driverName;
    private Long vehicleId;
    private Long driverId;
    private BigDecimal grossWeight;
    private BigDecimal tareWeight;
    private BigDecimal netWeight;
    private Instant weighedAt;
    private Long qualityReportId;
    private String remark;
}
