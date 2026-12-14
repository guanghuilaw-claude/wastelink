package com.wastelink.user;

import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.JwtService;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {
    private final AppUserRepository users;
    private final TenantRepository tenants;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(AppUserRepository users, TenantRepository tenants, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.tenants = tenants;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @Transactional
    public UserDtos.LoginResponse register(UserDtos.RegisterRequest req) {
        var c = req.company();
        if (tenants.existsByCreditCode(c.creditCode())) {
            throw BizException.conflict("该统一社会信用代码已注册，请联系企业负责人为你开通账号");
        }
        if (users.existsByUsername(req.username())) {
            throw BizException.conflict("用户名已被使用");
        }
        Tenant t = new Tenant();
        t.setName(c.name().trim());
        t.setType(c.type());
        t.setCreditCode(c.creditCode());
        t.setContactName(c.contactName());
        t.setContactPhone(c.contactPhone());
        t.setAddress(c.address());
        tenants.save(t);

        AppUser u = new AppUser();
        u.setTenantId(t.getId());
        u.setUsername(req.username());
        u.setPasswordHash(encoder.encode(req.password()));
        u.setDisplayName(req.displayName().trim());
        u.setPhone(req.phone());
        u.setRole(UserRole.OWNER);
        u.setLastLoginAt(Instant.now());
        users.save(u);
        return token(u, t);
    }

    @Transactional
    public UserDtos.LoginResponse login(UserDtos.LoginRequest req) {
        AppUser u = users.findByUsername(req.username().trim())
                .filter(x -> encoder.matches(req.password(), x.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("用户名或密码错误"));
        if (!u.isEnabled()) {
            throw new BadCredentialsException("账号已停用，请联系企业负责人");
        }
        Tenant t = null;
        if (u.getTenantId() != null) {
            t = tenants.findById(u.getTenantId()).orElseThrow();
            if (t.getStatus() != Tenant.Status.ACTIVE) {
                throw new BadCredentialsException("企业已停用，请联系平台");
            }
        }
        u.setLastLoginAt(Instant.now());
        return token(u, t);
    }

    @Transactional(readOnly = true)
    public UserDtos.AccountInfo me(Long userId) {
        AppUser u = users.findById(userId).orElseThrow(() -> BizException.notFound("账号"));
        Tenant t = u.getTenantId() == null ? null : tenants.findById(u.getTenantId()).orElseThrow();
        return info(u, t);
    }

    @Transactional
    public void changePassword(Long userId, UserDtos.ChangePasswordRequest req) {
        AppUser u = users.findById(userId).orElseThrow(() -> BizException.notFound("账号"));
        if (!encoder.matches(req.oldPassword(), u.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
    }

    private UserDtos.LoginResponse token(AppUser u, Tenant t) {
        var cu = new CurrentUser(u.getId(), u.getUsername(), t == null ? null : t.getId(),
                t == null ? null : t.getType(), u.getRole());
        return new UserDtos.LoginResponse(jwt.issue(cu), jwt.ttlSeconds(), info(u, t));
    }

    private static UserDtos.AccountInfo info(AppUser u, Tenant t) {
        return new UserDtos.AccountInfo(u.getId(), u.getUsername(), u.getDisplayName(), u.getRole(),
                u.getRole().label(), t == null ? null : t.getId(), t == null ? null : t.getName(),
                t == null ? null : t.getType(), t == null ? null : t.getType().label());
    }
}
