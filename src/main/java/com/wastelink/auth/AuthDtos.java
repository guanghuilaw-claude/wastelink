package com.wastelink.auth;

import java.time.Instant;

import com.wastelink.tenant.TenantType;
import com.wastelink.tenant.UserRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    /** 企业注册：注册时绑定企业角色，注册人成为该企业负责人。 */
    public record RegisterRequest(
            @NotBlank(message = "请填写企业名称") @Size(max = 128) String companyName,
            @NotBlank(message = "请填写统一社会信用代码")
            @Pattern(regexp = "^[0-9A-HJ-NPQRTUWXY]{2}\\d{6}[0-9A-HJ-NPQRTUWXY]{10}$",
                    message = "统一社会信用代码格式不正确") String creditCode,
            @NotNull(message = "请选择企业角色") TenantType tenantType,
            @NotBlank(message = "请填写联系人") @Size(max = 64) String contactName,
            @NotBlank(message = "请填写联系电话") @Size(max = 32) String contactPhone,
            @NotBlank(message = "请填写登录账号")
            @Pattern(regexp = "^[A-Za-z0-9_@.\\-]{4,64}$", message = "账号为 4–64 位字母、数字或 _@.-") String username,
            @NotBlank(message = "请填写密码") @Size(min = 8, max = 64, message = "密码长度为 8–64 位") String password) {
    }

    public record LoginRequest(@NotBlank(message = "请填写账号") String username,
                               @NotBlank(message = "请填写密码") String password) {
    }

    public record Profile(Long userId, String username, String displayName, UserRole role, String roleLabel,
                          Long tenantId, String tenantName, TenantType tenantType, String tenantTypeLabel) {
    }

    /** 注册结果：提交成功，等待平台审核。 */
    public record RegisterResponse(Long tenantId, String status, String message) {
    }

    public record LoginResponse(String token, Instant expiresAt, Profile profile) {
    }

    public record ChangePasswordRequest(@NotBlank String oldPassword,
                                        @NotBlank @Size(min = 8, max = 64, message = "密码长度为 8–64 位") String newPassword) {
    }
}
