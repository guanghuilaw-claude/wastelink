package com.wastelink.user;

import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.JwtService;
import com.wastelink.security.LoginThrottle;
import com.wastelink.tenant.Tenant;
import com.wastelink.tenant.TenantRepository;
import com.wastelink.wechat.WechatClient;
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
    private final WechatClient wechat;

    private final LoginThrottle throttle;

    public AuthService(AppUserRepository users, TenantRepository tenants, PasswordEncoder encoder, JwtService jwt,
                       WechatClient wechat, LoginThrottle throttle) {
        this.throttle = throttle;
        this.wechat = wechat;
        this.users = users;
        this.tenants = tenants;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @Transactional
    public UserDtos.RegisterResponse register(UserDtos.RegisterRequest req) {
        var c = req.company();
        var existing = tenants.findByCreditCode(c.creditCode());
        if (existing.isPresent()) {
            Tenant old = existing.get();
            if (old.getStatus() == Tenant.Status.PENDING_REVIEW) {
                throw BizException.conflict("该企业的注册正在审核中，请耐心等待");
            }
            if (old.getStatus() != Tenant.Status.REJECTED) {
                throw BizException.conflict("该统一社会信用代码已注册，请联系企业负责人为你开通账号");
            }
            // 上次审核未通过：作废旧申请，按本次填写的资料重新提交。未通过的企业不可能签过合同。
            users.deleteByTenantId(old.getId());
            tenants.delete(old);
            tenants.flush();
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
        users.save(u);
        return new UserDtos.RegisterResponse(t.getId(), t.getStatus().name(),
                "注册已提交，平台审核通过后即可用账号 " + u.getUsername() + " 登录");
    }

    @Transactional
    public UserDtos.LoginResponse login(UserDtos.LoginRequest req, String ip) {
        AppUser u = checkPassword(req.username(), req.password(), ip);
        Tenant t = activeTenant(u);
        u.setLastLoginAt(Instant.now());
        return token(u, t);
    }

    /** 小程序登录：微信已绑定账号则直接登录，否则返回绑定凭证。 */
    @Transactional
    public UserDtos.WxLoginResponse wxLogin(UserDtos.WxLoginRequest req) {
        String openid = wechat.openid(req.code());
        var bound = users.findByWxOpenid(openid);
        if (bound.isEmpty()) {
            return new UserDtos.WxLoginResponse(false, null, jwt.issueBindTicket(openid));
        }
        AppUser u = bound.get();
        Tenant t = activeTenant(u);
        u.setLastLoginAt(Instant.now());
        return new UserDtos.WxLoginResponse(true, token(u, t), null);
    }

    /** 用账号密码把当前微信绑定到账号；该账号原来绑定的微信会被替换。 */
    @Transactional
    public UserDtos.LoginResponse wxBind(UserDtos.WxBindRequest req, String ip) {
        String openid = jwt.parseBindTicket(req.bindTicket())
                .orElseThrow(() -> BizException.badRequest("绑定已过期，请重新进入小程序"));
        AppUser u = checkPassword(req.username(), req.password(), ip);
        if (u.getTenantId() == null) {
            throw BizException.badRequest("平台管理员请使用网页端登录");
        }
        Tenant t = activeTenant(u);
        users.findByWxOpenid(openid).filter(x -> !x.getId().equals(u.getId())).ifPresent(other -> {
            throw BizException.conflict("这个微信已绑定其他账号，请先在小程序“我的”里解除绑定");
        });
        u.setWxOpenid(openid);
        u.setWxBoundAt(Instant.now());
        u.setLastLoginAt(Instant.now());
        return token(u, t);
    }

    @Transactional
    public void wxUnbind(Long userId) {
        AppUser u = users.findById(userId).orElseThrow(() -> BizException.notFound("账号"));
        u.setWxOpenid(null);
        u.setWxBoundAt(null);
    }

    private AppUser checkPassword(String username, String password, String ip) {
        String name = username.trim();
        throttle.attempt(name, ip);
        AppUser u = users.findByUsername(name)
                .filter(x -> encoder.matches(password, x.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("用户名或密码错误"));
        throttle.succeeded(name, ip);
        if (!u.isEnabled()) {
            throw new BadCredentialsException("账号已停用，请联系企业负责人");
        }
        return u;
    }

    private Tenant activeTenant(AppUser u) {
        if (!u.isEnabled()) {
            throw new BadCredentialsException("账号已停用，请联系企业负责人");
        }
        if (u.getTenantId() == null) {
            return null;
        }
        Tenant t = tenants.findById(u.getTenantId()).orElseThrow();
        switch (t.getStatus()) {
            case ACTIVE -> {
            }
            case PENDING_REVIEW -> throw new BadCredentialsException("企业注册正在审核中，审核通过后即可登录");
            case REJECTED -> throw new BadCredentialsException("企业注册未通过审核：" + t.getReviewNote()
                    + "。请修改资料后重新注册");
            case DISABLED -> throw new BadCredentialsException("企业已停用，请联系平台");
        }
        return t;
    }

    @Transactional(readOnly = true)
    public UserDtos.AccountInfo me(Long userId) {
        AppUser u = users.findById(userId).orElseThrow(() -> BizException.notFound("账号"));
        Tenant t = u.getTenantId() == null ? null : tenants.findById(u.getTenantId()).orElseThrow();
        return info(u, t);
    }

    @Transactional
    public UserDtos.LoginResponse changePassword(Long userId, UserDtos.ChangePasswordRequest req) {
        AppUser u = users.findById(userId).orElseThrow(() -> BizException.notFound("账号"));
        if (!encoder.matches(req.oldPassword(), u.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
        // 其他设备上的登录失效；本次操作的设备换发新令牌
        u.revokeTokens();
        return token(u, activeTenant(u));
    }

    private UserDtos.LoginResponse token(AppUser u, Tenant t) {
        var cu = new CurrentUser(u.getId(), u.getUsername(), t == null ? null : t.getId(),
                t == null ? null : t.getType(), u.getRole(), u.getTokenVersion());
        return new UserDtos.LoginResponse(jwt.issue(cu), jwt.ttlSeconds(), info(u, t));
    }

    private static UserDtos.AccountInfo info(AppUser u, Tenant t) {
        return new UserDtos.AccountInfo(u.getId(), u.getUsername(), u.getDisplayName(), u.getRole(),
                u.getRole().label(), t == null ? null : t.getId(), t == null ? null : t.getName(),
                t == null ? null : t.getType(), t == null ? null : t.getType().label(), u.getWxOpenid() != null);
    }
}
