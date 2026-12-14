package com.wastelink.inspection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.wastelink.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** 第三方检测报告：低位热值和含水率以此为准。 */
@Entity
@Table(name = "inspection_report")
public class InspectionReport extends BaseEntity {

    @Column(name = "contract_id", nullable = false, updatable = false)
    private Long contractId;

    @Column(name = "report_no", nullable = false)
    private String reportNo;

    @Column(nullable = false)
    private String agency;

    @Column(name = "sampled_at")
    private LocalDate sampledAt;

    @Column(name = "lhv_kcal", nullable = false)
    private Integer lhvKcal;

    @Column(name = "moisture_pct", nullable = false)
    private BigDecimal moisturePct;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "file_path")
    private String filePath;

    @Column(name = "file_content_type")
    private String fileContentType;

    @Column(name = "uploaded_by_tenant_id", nullable = false, updatable = false)
    private Long uploadedByTenantId;

    @Column(name = "uploaded_by_user_id", nullable = false, updatable = false)
    private Long uploadedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportStatus status = ReportStatus.PENDING;

    @Column(name = "confirmed_by_user_id")
    private Long confirmedByUserId;

    @Column(name = "confirmed_at")
    private OffsetDateTime confirmedAt;

    @Column(name = "reject_reason")
    private String rejectReason;

    protected InspectionReport() {
    }

    public InspectionReport(Long contractId, Long uploadedByTenantId, Long uploadedByUserId) {
        this.contractId = contractId;
        this.uploadedByTenantId = uploadedByTenantId;
        this.uploadedByUserId = uploadedByUserId;
    }

    public void confirm(Long userId) {
        status = ReportStatus.CONFIRMED;
        confirmedByUserId = userId;
        confirmedAt = OffsetDateTime.now();
        rejectReason = null;
    }

    public void reject(Long userId, String reason) {
        status = ReportStatus.REJECTED;
        confirmedByUserId = userId;
        confirmedAt = OffsetDateTime.now();
        rejectReason = reason;
    }

    public Long getContractId() { return contractId; }
    public String getReportNo() { return reportNo; }
    public void setReportNo(String reportNo) { this.reportNo = reportNo; }
    public String getAgency() { return agency; }
    public void setAgency(String agency) { this.agency = agency; }
    public LocalDate getSampledAt() { return sampledAt; }
    public void setSampledAt(LocalDate sampledAt) { this.sampledAt = sampledAt; }
    public Integer getLhvKcal() { return lhvKcal; }
    public void setLhvKcal(Integer lhvKcal) { this.lhvKcal = lhvKcal; }
    public BigDecimal getMoisturePct() { return moisturePct; }
    public void setMoisturePct(BigDecimal moisturePct) { this.moisturePct = moisturePct; }
    public String getFileName() { return fileName; }
    public String getFilePath() { return filePath; }
    public String getFileContentType() { return fileContentType; }
    public void setFile(String name, String path, String contentType) {
        this.fileName = name;
        this.filePath = path;
        this.fileContentType = contentType;
    }
    public Long getUploadedByTenantId() { return uploadedByTenantId; }
    public Long getUploadedByUserId() { return uploadedByUserId; }
    public ReportStatus getStatus() { return status; }
    public OffsetDateTime getConfirmedAt() { return confirmedAt; }
    public String getRejectReason() { return rejectReason; }
}
