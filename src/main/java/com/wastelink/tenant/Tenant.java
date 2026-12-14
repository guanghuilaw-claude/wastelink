package com.wastelink.tenant;

import com.wastelink.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "tenant")
public class Tenant extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "credit_code", nullable = false, unique = true)
    private String creditCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "tenant_type", nullable = false)
    private TenantType type;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_phone")
    private String contactPhone;

    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantStatus status = TenantStatus.PENDING_REVIEW;

    @Column(name = "review_remark")
    private String reviewRemark;

    @Column(name = "reviewed_at")
    private java.time.OffsetDateTime reviewedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    protected Tenant() {
    }

    public Tenant(String name, String creditCode, TenantType type) {
        this.name = name;
        this.creditCode = creditCode;
        this.type = type;
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCreditCode() { return creditCode; }
    public TenantType getType() { return type; }
    public String getContactName() { return contactName; }
    public void setContactName(String contactName) { this.contactName = contactName; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public TenantStatus getStatus() { return status; }
    public void setStatus(TenantStatus status) { this.status = status; }
    public String getReviewRemark() { return reviewRemark; }
    public java.time.OffsetDateTime getReviewedAt() { return reviewedAt; }

    /** 平台审核结果。 */
    public void review(boolean approved, String remark, Long adminUserId) {
        this.status = approved ? TenantStatus.ACTIVE : TenantStatus.REJECTED;
        this.reviewRemark = remark;
        this.reviewedAt = java.time.OffsetDateTime.now();
        this.reviewedBy = adminUserId;
    }
}
