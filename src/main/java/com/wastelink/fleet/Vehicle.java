package com.wastelink.fleet;

import java.math.BigDecimal;

import com.wastelink.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "vehicle")
public class Vehicle extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "plate_no", nullable = false)
    private String plateNo;

    @Column(name = "vehicle_type")
    private String vehicleType;

    @Column(name = "load_capacity_ton")
    private BigDecimal loadCapacityTon;

    private String remark;

    @Column(nullable = false)
    private boolean enabled = true;

    protected Vehicle() {
    }

    public Vehicle(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getTenantId() { return tenantId; }
    public String getPlateNo() { return plateNo; }
    public void setPlateNo(String plateNo) { this.plateNo = plateNo; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public BigDecimal getLoadCapacityTon() { return loadCapacityTon; }
    public void setLoadCapacityTon(BigDecimal loadCapacityTon) { this.loadCapacityTon = loadCapacityTon; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}
