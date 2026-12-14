package com.wastelink.user;

import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.JwtService;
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

    public AuthService(AppUserRepository users, TenantRepository tenants, PasswordEncoder encoder, JwtService jwt,
                       WechatClient wechat) {
        this.wechat = wechat;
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
        AppUser u = checkPassword(req.username(), req.password());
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
    public UserDtos.LoginResponse wxBind(UserDtos.WxBindRequest req) {
        String openid = jwt.parseBindTicket(req.bindTicket())
                .orElseThrow(() -> BizException.badRequest("绑定已过期，请重新进入小程序"));
        AppUser u = checkPassword(req.username(), req.password());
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

    private AppUser checkPassword(String username, String password) {
        AppUser u = users.findByUsername(username.trim())
                .filter(x -> encoder.matches(password, x.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("用户名或密码错误"));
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
        if (t.getStatus() != Tenant.Status.ACTIVE) {
            throw new BadCredentialsException("企业已停用，请联系平台");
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
                t == null ? null : t.getType(), t == null ? null : t.getType().label(), u.getWxOpenid() != null);
    }
}
