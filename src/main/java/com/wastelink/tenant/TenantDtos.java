package com.wastelink.tenant;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class TenantDtos {

    private TenantDtos() {
    }

    public record TenantView(Long id, String name, String creditCode, TenantType type, String typeLabel,
                             String contactName, String contactPhone, String address, TenantStatus status,
                             String statusLabel, String reviewRemark, OffsetDateTime reviewedAt,
                             OffsetDateTime createdAt) {
        public static TenantView of(Tenant t) {
            return new TenantView(t.getId(), t.getName(), t.getCreditCode(), t.getType(), t.getType().label(),
                    t.getContactName(), t.getContactPhone(), t.getAddress(), t.getStatus(), t.getStatus().label(),
                    t.getReviewRemark(), t.getReviewedAt(), t.getCreatedAt());
        }
    }

    /** 合作方目录只暴露名称和角色。 */
    public record PartnerView(Long id, String name, TenantType type, String typeLabel) {
        public static PartnerView of(Tenant t) {
            return new PartnerView(t.getId(), t.getName(), t.getType(), t.getType().label());
        }
    }

    public record UpdateTenantRequest(@NotBlank @Size(max = 128) String name,
                                      @Size(max = 64) String contactName,
                                      @Size(max = 32) String contactPhone,
                                      @Size(max = 256) String address) {
    }

    public record UserView(Long id, String username, String displayName, String phone, UserRole role,
                           String roleLabel, boolean enabled, OffsetDateTime createdAt) {
        public static UserView of(AppUser u) {
            return new UserView(u.getId(), u.getUsername(), u.getDisplayName(), u.getPhone(), u.getRole(),
                    u.getRole().label(), u.isEnabled(), u.getCreatedAt());
        }
    }

    public record CreateUserRequest(
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_@.\\-]{4,64}$", message = "账号为 4–64 位字母、数字或 _@.-") String username,
            @NotBlank @Size(max = 64) String displayName,
            @Size(max = 32) String phone,
            @NotNull UserRole role,
            @NotBlank @Size(min = 8, max = 64, message = "密码长度为 8–64 位") String password) {
    }

    public record UpdateUserRequest(@NotBlank @Size(max = 64) String displayName,
                                    @Size(max = 32) String phone,
                                    @NotNull UserRole role,
                                    boolean enabled) {
    }

    public record ResetPasswordRequest(@NotBlank @Size(min = 8, max = 64, message = "密码长度为 8–64 位") String password) {
    }
}
