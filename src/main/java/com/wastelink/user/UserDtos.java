package com.wastelink.user;

import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class UserDtos {
    private UserDtos() {
    }

    public static final String USERNAME_REGEX = "^[A-Za-z0-9_]{3,50}$";
    public static final String USERNAME_MSG = "用户名为 3-50 位字母、数字或下划线";

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    public record AccountInfo(Long userId, String username, String displayName, UserRole role, String roleLabel,
                              Long tenantId, String tenantName, TenantType tenantType, String tenantTypeLabel,
                              boolean wxBound) {
    }

    /** 小程序 wx.login 拿到的 code */
    public record WxLoginRequest(@NotBlank(message = "缺少微信登录凭证") String code) {
    }

    /** bound=true 时 login 有值；否则用 bindTicket 调 /api/auth/wx-bind 绑定账号 */
    public record WxLoginResponse(boolean bound, LoginResponse login, String bindTicket) {
    }

    public record WxBindRequest(@NotBlank(message = "绑定已过期，请重新进入小程序") String bindTicket,
                                @NotBlank(message = "请输入用户名") String username,
                                @NotBlank(message = "请输入密码") String password) {
    }

    public record LoginResponse(String token, long expiresIn, AccountInfo account) {
    }

    /** 注册结果：企业进入待审核，审核通过后才能登录 */
    public record RegisterResponse(Long tenantId, String status, String message) {
    }

    public record CompanyInfo(
            @NotBlank(message = "企业名称不能为空") @Size(max = 200) String name,
            @NotNull(message = "请选择企业角色") TenantType type,
            @NotBlank(message = "统一社会信用代码不能为空") @Pattern(regexp = "^[0-9A-Z]{18}$", message = "统一社会信用代码应为 18 位数字或大写字母") String creditCode,
            @Size(max = 50) String contactName,
            @Size(max = 30) String contactPhone,
            @Size(max = 300) String address) {
    }

    /** 注册 = 创建企业（绑定角色）+ 企业负责人账号 */
    public record RegisterRequest(
            @NotNull @Valid CompanyInfo company,
            @NotBlank @Pattern(regexp = USERNAME_REGEX, message = USERNAME_MSG) String username,
            @NotBlank @Size(min = 8, max = 64, message = "密码长度 8-64 位") String password,
            @NotBlank @Size(max = 50) String displayName,
            @Size(max = 30) String phone) {
    }

    public record CreateUserRequest(
            @NotBlank @Pattern(regexp = USERNAME_REGEX, message = USERNAME_MSG) String username,
            @NotBlank @Size(min = 8, max = 64, message = "密码长度 8-64 位") String password,
            @NotBlank @Size(max = 50) String displayName,
            @Size(max = 30) String phone,
            @NotNull UserRole role) {
    }

    public record UpdateUserRequest(@NotBlank @Size(max = 50) String displayName, @Size(max = 30) String phone,
                                    @NotNull UserRole role, boolean enabled) {
    }

    public record ResetPasswordRequest(@NotBlank @Size(min = 8, max = 64, message = "密码长度 8-64 位") String password) {
    }

    public record ChangePasswordRequest(@NotBlank String oldPassword,
                                        @NotBlank @Size(min = 8, max = 64, message = "密码长度 8-64 位") String newPassword) {
    }

    public record UserView(Long id, String username, String displayName, String phone, UserRole role,
                           String roleLabel, boolean enabled, Instant lastLoginAt, Instant createdAt) {
        public static UserView of(AppUser u) {
            return new UserView(u.getId(), u.getUsername(), u.getDisplayName(), u.getPhone(), u.getRole(),
                    u.getRole().label(), u.isEnabled(), u.getLastLoginAt(), u.getCreatedAt());
        }
    }
}
