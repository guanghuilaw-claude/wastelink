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
    /** 供货合同（→ 焚烧厂）；往上各层的收购合同见 {@link TicketLink} */
    private Long contractId;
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
