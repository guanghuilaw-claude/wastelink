package com.wastelink.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wastelink.auth.AuthDtos.LoginRequest;
import com.wastelink.auth.AuthDtos.LoginResponse;
import com.wastelink.auth.AuthDtos.Profile;
import com.wastelink.auth.AuthDtos.RegisterRequest;
import com.wastelink.common.BusinessException;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.JwtService;
import com.wastelink.tenant.AppUser;
import com.wastelink.tenant.AppUserRepository;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.tenant.UserRole;

@Service
public class AuthService {

    private static final String BAD_CREDENTIALS = "账号或密码错误";

    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(TenantRepository tenants, AppUserRepository users, PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.tenants = tenants;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthDtos.RegisterResponse register(RegisterRequest req) {
        String creditCode = req.creditCode().trim().toUpperCase();
        if (tenants.existsByCreditCode(creditCode)) {
            throw BusinessException.conflict("该统一社会信用代码已注册，请联系企业负责人为你开通账号");
        }
        if (users.existsByUsername(req.username())) {
            throw BusinessException.conflict("该账号已被使用");
        }
        Tenant tenant = new Tenant(req.companyName().trim(), creditCode, req.tenantType());
        tenant.setContactName(req.contactName());
        tenant.setContactPhone(req.contactPhone());
        tenants.save(tenant);

        AppUser owner = new AppUser(tenant.getId(), req.username(), passwordEncoder.encode(req.password()),
                req.contactName(), UserRole.OWNER);
        owner.setPhone(req.contactPhone());
        users.save(owner);
        return new AuthDtos.RegisterResponse(tenant.getId(), tenant.getStatus().name(),
                "注册资料已提交，平台审核通过后即可用该账号登录");
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest req) {
        AppUser user = users.findByUsername(req.username().trim())
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", BAD_CREDENTIALS));
        if (!user.isEnabled()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "ACCOUNT_INACTIVE", "账号已停用，请联系企业负责人");
        }
        Tenant tenant = null;
        if (user.getTenantId() != null) {
            tenant = tenants.findById(user.getTenantId()).orElseThrow();
            switch (tenant.getStatus()) {
                case ACTIVE -> { }
                case PENDING_REVIEW -> throw new BusinessException(HttpStatus.FORBIDDEN, "TENANT_PENDING_REVIEW",
                        "企业资料正在等待平台审核，审核通过后即可登录");
                case REJECTED -> throw new BusinessException(HttpStatus.FORBIDDEN, "TENANT_REJECTED",
                        "企业注册未通过平台审核" + (tenant.getReviewRemark() == null ? "" : "：" + tenant.getReviewRemark())
                                + "。如需重新提交请联系平台");
                case DISABLED -> throw new BusinessException(HttpStatus.UNAUTHORIZED, "ACCOUNT_INACTIVE",
                        "所属企业已被停用，请联系平台");
            }
        }
        return respond(user, tenant);
    }

    @Transactional(readOnly = true)
    public Profile me() {
        CurrentUser cu = CurrentUser.get();
        AppUser user = users.findById(cu.userId()).orElseThrow();
        Tenant tenant = user.getTenantId() == null ? null : tenants.findById(user.getTenantId()).orElseThrow();
        return profile(user, tenant);
    }

    @Transactional
    public void changePassword(AuthDtos.ChangePasswordRequest req) {
        AppUser user = users.findById(CurrentUser.get().userId()).orElseThrow();
        if (!passwordEncoder.matches(req.oldPassword(), user.getPasswordHash())) {
            throw BusinessException.badRequest("原密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
    }

    private LoginResponse respond(AppUser user, Tenant tenant) {
        JwtService.IssuedToken t = jwtService.issue(user, tenant);
        return new LoginResponse(t.token(), t.expiresAt(), profile(user, tenant));
    }

    static Profile profile(AppUser user, Tenant tenant) {
        return new Profile(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole(),
                user.getRole().label(),
                tenant == null ? null : tenant.getId(),
                tenant == null ? null : tenant.getName(),
                tenant == null ? null : tenant.getType(),
                tenant == null ? null : tenant.getType().label());
    }
}
