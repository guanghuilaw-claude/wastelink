package com.wastelink.security;

import com.wastelink.common.BizException;
import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;

public final class SecurityUtils {
    private SecurityUtils() {
    }

    public static CurrentUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CurrentUser u)) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return u;
    }

    /** 当前企业 ID；平台管理员调用企业接口时报错。 */
    public static Long tenantId() {
        CurrentUser u = current();
        if (u.tenantId() == null) {
            throw BizException.forbidden("该功能仅限企业账号使用");
        }
        return u.tenantId();
    }

    public static void requireTenantType(TenantType... types) {
        CurrentUser u = current();
        if (u.tenantType() == null || Arrays.stream(types).noneMatch(t -> t == u.tenantType())) {
            throw BizException.forbidden("当前企业类型不能执行此操作");
        }
    }

    /** 要求账号角色在给定范围内（如仅负责人、主管可操作）。 */
    public static void requireRole(UserRole... roles) {
        CurrentUser u = current();
        if (Arrays.stream(roles).noneMatch(r -> r == u.role())) {
            throw BizException.forbidden("当前账号角色没有权限执行此操作");
        }
    }
}
