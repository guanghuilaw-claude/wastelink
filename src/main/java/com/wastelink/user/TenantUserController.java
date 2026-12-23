package com.wastelink.user;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.security.LoginThrottle;
import com.wastelink.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 企业内账号管理：负责人管理本企业的负责人、主管、操作员账号。 */
@RestController
@RequestMapping("/api/users")
public class TenantUserController {
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    private final LoginThrottle throttle;

    public TenantUserController(AppUserRepository users, PasswordEncoder encoder, LoginThrottle throttle) {
        this.throttle = throttle;
        this.users = users;
        this.encoder = encoder;
    }

    @GetMapping
    public ApiResponse<List<UserDtos.UserView>> list() {
        SecurityUtils.requireRole(UserRole.OWNER, UserRole.SUPERVISOR);
        return ApiResponse.ok(users.findByTenantIdOrderById(SecurityUtils.tenantId()).stream()
                .map(UserDtos.UserView::of).toList());
    }

    @PostMapping
    @Transactional
    public ApiResponse<UserDtos.UserView> create(@Valid @RequestBody UserDtos.CreateUserRequest req) {
        SecurityUtils.requireRole(UserRole.OWNER);
        checkRole(req.role());
        if (users.existsByUsername(req.username())) {
            throw BizException.conflict("用户名已被使用");
        }
        AppUser u = new AppUser();
        u.setTenantId(SecurityUtils.tenantId());
        u.setUsername(req.username());
        u.setPasswordHash(encoder.encode(req.password()));
        u.setDisplayName(req.displayName().trim());
        u.setPhone(req.phone());
        u.setRole(req.role());
        return ApiResponse.ok(UserDtos.UserView.of(users.save(u)));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<UserDtos.UserView> update(@PathVariable Long id, @Valid @RequestBody UserDtos.UpdateUserRequest req) {
        SecurityUtils.requireRole(UserRole.OWNER);
        checkRole(req.role());
        AppUser u = load(id);
        boolean losesOwner = u.getRole() == UserRole.OWNER && u.isEnabled()
                && (req.role() != UserRole.OWNER || !req.enabled());
        if (losesOwner && users.countByTenantIdAndRoleAndEnabledTrue(u.getTenantId(), UserRole.OWNER) <= 1) {
            throw BizException.badRequest("企业至少需要保留一个启用的负责人账号");
        }
        if (u.getRole() != req.role() || u.isEnabled() != req.enabled()) {
            u.revokeTokens();
        }
        u.setDisplayName(req.displayName().trim());
        u.setPhone(req.phone());
        u.setRole(req.role());
        u.setEnabled(req.enabled());
        return ApiResponse.ok(UserDtos.UserView.of(u));
    }

    @PostMapping("/{id}/reset-password")
    @Transactional
    public ApiResponse<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody UserDtos.ResetPasswordRequest req) {
        SecurityUtils.requireRole(UserRole.OWNER);
        AppUser u = load(id);
        u.setPasswordHash(encoder.encode(req.password()));
        // 重置密码即收回账号：旧登录失效，绑定的微信也要用新密码重新绑定
        u.revokeTokens();
        u.setWxOpenid(null);
        u.setWxBoundAt(null);
        throttle.unlock(u.getUsername());
        return ApiResponse.ok();
    }

    private AppUser load(Long id) {
        return users.findById(id)
                .filter(u -> SecurityUtils.tenantId().equals(u.getTenantId()))
                .orElseThrow(() -> BizException.notFound("账号"));
    }

    private static void checkRole(UserRole role) {
        if (role == UserRole.PLATFORM_ADMIN) {
            throw BizException.badRequest("不能创建平台管理员账号");
        }
    }
}
