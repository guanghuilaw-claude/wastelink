package com.wastelink.security;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

import com.wastelink.tenant.AppUser;
import com.wastelink.tenant.AppUserRepository;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 每次请求确认账号和企业仍然可用：账号被停用或企业被平台停用后，已签发的登录凭证立即失效。
 * 不注册为 Spring Bean，只挂在安全过滤链上。
 */
class AccountStatusFilter extends OncePerRequestFilter {

    private final AppUserRepository users;
    private final TenantRepository tenants;

    AccountStatusFilter(AppUserRepository users, TenantRepository tenants) {
        this.users = users;
        this.tenants = tenants;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            CurrentUser cu = CurrentUser.fromJwt(jwt);
            AppUser user = users.findById(cu.userId()).orElse(null);
            String problem = null;
            if (user == null || !user.isEnabled() || user.getRole() != cu.role()) {
                problem = "账号已停用或权限已变更，请重新登录";
            } else if (cu.tenantId() != null) {
                Tenant tenant = tenants.findById(cu.tenantId()).orElse(null);
                if (tenant == null || !tenant.isActive()) {
                    problem = "所属企业已被停用，请联系平台";
                }
            }
            if (problem != null) {
                SecurityContextHolder.clearContext();
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write("{\"code\":\"ACCOUNT_INACTIVE\",\"message\":\"" + problem + "\",\"details\":[]}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
