package com.wastelink.weighbill;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.wastelink.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** 地磅单：焚烧厂过磅出具，重量以此为准。 */
@Entity
@Table(name = "weighbill")
public class Weighbill extends BaseEntity {

    /** 录入的焚烧厂 */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "supply_contract_id", nullable = false)
    private Long supplyContractId;

    @Column(name = "purchase_contract_id")
    private Long purchaseContractId;

    @Column(name = "inspection_report_id")
    private Long inspectionReportId;

    @Column(name = "bill_no", nullable = false)
    private String billNo;

    @Column(name = "plate_no", nullable = false)
    private String plateNo;

    @Column(name = "driver_name")
    private String driverName;

    @Column(name = "gross_ton", nullable = false)
    private BigDecimal grossTon;

    @Column(name = "tare_ton", nullable = false)
    private BigDecimal tareTon;

    @Column(name = "net_ton", nullable = false)
    private BigDecimal netTon;

    @Column(name = "weighed_at", nullable = false)
    private OffsetDateTime weighedAt;

    private String remark;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    protected Weighbill() {
    }

    public Weighbill(Long tenantId, Long createdByUserId) {
        this.tenantId = tenantId;
        this.createdByUserId = createdByUserId;
    }

    public void setWeights(BigDecimal gross, BigDecimal tare) {
        this.grossTon = gross;
        this.tareTon = tare;
        this.netTon = gross.subtract(tare);
    }

    public Long getTenantId() { return tenantId; }
    public Long getSupplyContractId() { return supplyContractId; }
    public void setSupplyContractId(Long supplyContractId) { this.supplyContractId = supplyContractId; }
    public Long getPurchaseContractId() { return purchaseContractId; }
    public void setPurchaseContractId(Long purchaseContractId) { this.purchaseContractId = purchaseContractId; }
    public Long getInspectionReportId() { return inspectionReportId; }
    public void setInspectionReportId(Long inspectionReportId) { this.inspectionReportId = inspectionReportId; }
    public String getBillNo() { return billNo; }
    public void setBillNo(String billNo) { this.billNo = billNo; }
    public String getPlateNo() { return plateNo; }
    public void setPlateNo(String plateNo) { this.plateNo = plateNo; }
    public String getDriverName() { return driverName; }
    public void setDriverName(String driverName) { this.driverName = driverName; }
    public BigDecimal getGrossTon() { return grossTon; }
    public BigDecimal getTareTon() { return tareTon; }
    public BigDecimal getNetTon() { return netTon; }
    public OffsetDateTime getWeighedAt() { return weighedAt; }
    public void setWeighedAt(OffsetDateTime weighedAt) { this.weighedAt = weighedAt; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public Long getCreatedByUserId() { return createdByUserId; }
}
