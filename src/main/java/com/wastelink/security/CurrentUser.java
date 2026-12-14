package com.wastelink.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import com.wastelink.common.BusinessException;
import com.wastelink.tenant.TenantType;
import com.wastelink.tenant.UserRole;

/** 当前登录用户。租户信息只来自已验证的 JWT，不信任前端传参。 */
public record CurrentUser(Long userId, String username, Long tenantId, TenantType tenantType, UserRole role) {

    public static CurrentUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new BusinessException(org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "请先登录");
        }
        return fromJwt(jwt);
    }

    static CurrentUser fromJwt(Jwt jwt) {
        Number uid = jwt.getClaim(JwtService.CLAIM_USER_ID);
        Number tid = jwt.getClaim(JwtService.CLAIM_TENANT_ID);
        String ttype = jwt.getClaimAsString(JwtService.CLAIM_TENANT_TYPE);
        return new CurrentUser(uid.longValue(), jwt.getSubject(),
                tid == null ? null : tid.longValue(),
                ttype == null ? null : TenantType.valueOf(ttype),
                UserRole.valueOf(jwt.getClaimAsString(JwtService.CLAIM_ROLE)));
    }

    /** 企业账号的租户号；平台管理员调用企业接口时报错。 */
    public Long requireTenantId() {
        if (tenantId == null) {
            throw BusinessException.forbidden("该功能仅限企业账号使用");
        }
        return tenantId;
    }

    public void requireTenantType(TenantType type, String action) {
        requireTenantId();
        if (tenantType != type) {
            throw BusinessException.forbidden("只有" + type.label() + "可以" + action);
        }
    }

    public boolean isManager() {
        return role == UserRole.OWNER || role == UserRole.SUPERVISOR;
    }

    public void requireManager(String action) {
        if (!isManager()) {
            throw BusinessException.forbidden("只有负责人或主管可以" + action);
        }
    }
}
