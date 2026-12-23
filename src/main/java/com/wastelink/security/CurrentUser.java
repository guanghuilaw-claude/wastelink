package com.wastelink.security;

import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;

/** 当前登录用户。平台管理员的 tenantId 与 tenantType 为空。 */
public record CurrentUser(Long userId, String username, Long tenantId, TenantType tenantType, UserRole role,
                          int tokenVersion) {
    public boolean isPlatformAdmin() {
        return role == UserRole.PLATFORM_ADMIN;
    }
}
