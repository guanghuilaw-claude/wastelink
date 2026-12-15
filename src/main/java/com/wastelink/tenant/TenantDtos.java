package com.wastelink.tenant;

import com.wastelink.common.TenantType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class TenantDtos {
    private TenantDtos() {
    }

    public record TenantView(Long id, String name, TenantType type, String typeLabel, String creditCode,
                             String contactName, String contactPhone, String address, Tenant.Status status,
                             String statusLabel, String reviewNote, Instant reviewedAt, Instant createdAt) {
        public static TenantView of(Tenant t) {
            return new TenantView(t.getId(), t.getName(), t.getType(), t.getType().label(), t.getCreditCode(),
                    t.getContactName(), t.getContactPhone(), t.getAddress(), t.getStatus(), t.getStatus().label(),
                    t.getReviewNote(), t.getReviewedAt(), t.getCreatedAt());
        }
    }

    /** 企业名录：签合同时查找对方企业，只暴露必要信息。 */
    public record DirectoryEntry(Long id, String name, TenantType type, String typeLabel) {
        public static DirectoryEntry of(Tenant t) {
            return new DirectoryEntry(t.getId(), t.getName(), t.getType(), t.getType().label());
        }
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 50) String contactName,
            @Size(max = 30) String contactPhone,
            @Size(max = 300) String address) {
    }
}
