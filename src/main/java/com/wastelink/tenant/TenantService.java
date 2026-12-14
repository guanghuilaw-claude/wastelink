package com.wastelink.tenant;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.wastelink.common.BusinessException;
import com.wastelink.security.CurrentUser;
import com.wastelink.tenant.TenantDtos.CreateUserRequest;
import com.wastelink.tenant.TenantDtos.PartnerView;
import com.wastelink.tenant.TenantDtos.TenantView;
import com.wastelink.tenant.TenantDtos.UpdateTenantRequest;
import com.wastelink.tenant.TenantDtos.UpdateUserRequest;
import com.wastelink.tenant.TenantDtos.UserView;

/** 本企业信息与企业内账号管理。所有操作限定在当前登录企业内。 */
@Service
public class TenantService {

    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;

    public TenantService(TenantRepository tenants, AppUserRepository users, PasswordEncoder passwordEncoder) {
        this.tenants = tenants;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public TenantView myTenant() {
        return TenantView.of(load(CurrentUser.get().requireTenantId()));
    }

    @Transactional
    public TenantView updateMyTenant(UpdateTenantRequest req) {
        CurrentUser cu = CurrentUser.get();
        requireOwner(cu, "修改企业信息");
        Tenant t = load(cu.requireTenantId());
        t.setName(req.name().trim());
        t.setContactName(req.contactName());
        t.setContactPhone(req.contactPhone());
        t.setAddress(req.address());
        return TenantView.of(t);
    }

    /** 合作方目录：签合同时选择对方企业。 */
    @Transactional(readOnly = true)
    public List<PartnerView> searchPartners(TenantType type, String keyword) {
        CurrentUser.get().requireTenantId();
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return tenants.searchActive(type, kw, PageRequest.of(0, 50)).stream().map(PartnerView::of).toList();
    }

    @Transactional(readOnly = true)
    public List<UserView> listUsers() {
        return users.findByTenantIdOrderById(CurrentUser.get().requireTenantId()).stream().map(UserView::of).toList();
    }

    @Transactional
    public UserView createUser(CreateUserRequest req) {
        CurrentUser cu = CurrentUser.get();
        requireOwner(cu, "添加账号");
        requireEnterpriseRole(req.role());
        if (users.existsByUsername(req.username())) {
            throw BusinessException.conflict("该账号已被使用");
        }
        AppUser u = new AppUser(cu.requireTenantId(), req.username(), passwordEncoder.encode(req.password()),
                req.displayName(), req.role());
        u.setPhone(req.phone());
        return UserView.of(users.save(u));
    }

    @Transactional
    public UserView updateUser(Long id, UpdateUserRequest req) {
        CurrentUser cu = CurrentUser.get();
        requireOwner(cu, "修改账号");
        requireEnterpriseRole(req.role());
        AppUser u = users.findByIdAndTenantId(id, cu.requireTenantId())
                .orElseThrow(() -> BusinessException.notFound("账号"));
        boolean losesOwner = u.getRole() == UserRole.OWNER && u.isEnabled()
                && (req.role() != UserRole.OWNER || !req.enabled());
        if (losesOwner && users.countByTenantIdAndRoleAndEnabledTrue(cu.tenantId(), UserRole.OWNER) <= 1) {
            throw BusinessException.badRequest("企业至少需要保留一个启用的负责人账号");
        }
        u.setDisplayName(req.displayName());
        u.setPhone(req.phone());
        u.setRole(req.role());
        u.setEnabled(req.enabled());
        return UserView.of(u);
    }

    @Transactional
    public void resetPassword(Long id, String password) {
        CurrentUser cu = CurrentUser.get();
        requireOwner(cu, "重置密码");
        AppUser u = users.findByIdAndTenantId(id, cu.requireTenantId())
                .orElseThrow(() -> BusinessException.notFound("账号"));
        u.setPasswordHash(passwordEncoder.encode(password));
    }

    private Tenant load(Long id) {
        return tenants.findById(id).orElseThrow(() -> BusinessException.notFound("企业"));
    }

    private static void requireOwner(CurrentUser cu, String action) {
        cu.requireTenantId();
        if (cu.role() != UserRole.OWNER) {
            throw BusinessException.forbidden("只有企业负责人可以" + action);
        }
    }

    private static void requireEnterpriseRole(UserRole role) {
        if (!role.isEnterpriseRole()) {
            throw BusinessException.badRequest("企业账号只能设为负责人、主管或操作员");
        }
    }
}
