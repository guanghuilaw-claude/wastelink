package com.wastelink.fleet;

import com.wastelink.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "vehicle")
@Getter
@Setter
public class Vehicle extends BaseEntity {
    private Long tenantId;
    private String plateNo;
    private String vehicleType;
    private BigDecimal loadCapacityTon;
    private boolean enabled = true;
    private String remark;
}
