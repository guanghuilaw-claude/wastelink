package com.wastelink.security;

import com.wastelink.common.TenantType;
import com.wastelink.common.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {
    private static final String BIND_TICKET = "wx-bind";
    private final SecretKey key;
    private final Duration ttl;

    public JwtService(JwtProperties props) {
        String secret = props.secret();
        // 没有默认值：用写在代码里的密钥签发令牌，看过代码的人就能冒充任何账号
        if (secret == null || secret.length() < 32 || secret.startsWith("dev-only-secret")) {
            throw new IllegalStateException("请设置环境变量 JWT_SECRET：至少 32 个随机字符，可用 openssl rand -hex 32 生成");
        }
        this.key = Keys.hmacShaKeyFor(props.secret().getBytes(StandardCharsets.UTF_8));
        this.ttl = Duration.ofHours(props.ttlHours());
    }

    public String issue(CurrentUser u) {
        Instant now = Instant.now();
        var b = Jwts.builder()
                .subject(String.valueOf(u.userId()))
                .claim("username", u.username())
                .claim("role", u.role().name())
                .claim("ver", u.tokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)));
        if (u.tenantId() != null) {
            b.claim("tid", u.tenantId()).claim("ttype", u.tenantType().name());
        }
        return b.signWith(key).compact();
    }

    /** 微信绑定凭证：未绑定的微信用户凭它在 10 分钟内完成账号绑定。不能当登录令牌用。 */
    public String issueBindTicket(String openid) {
        Instant now = Instant.now();
        return Jwts.builder().subject(openid).claim("typ", BIND_TICKET)
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(Duration.ofMinutes(10))))
                .signWith(key).compact();
    }

    public Optional<String> parseBindTicket(String ticket) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(ticket).getPayload();
            return BIND_TICKET.equals(c.get("typ", String.class)) ? Optional.of(c.getSubject()) : Optional.empty();
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Optional<CurrentUser> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (c.get("typ") != null || c.get("role") == null) {
                return Optional.empty();
            }
            Number tid = c.get("tid", Number.class);
            String ttype = c.get("ttype", String.class);
            Number ver = c.get("ver", Number.class);
            return Optional.of(new CurrentUser(
                    Long.valueOf(c.getSubject()),
                    c.get("username", String.class),
                    tid == null ? null : tid.longValue(),
                    ttype == null ? null : TenantType.valueOf(ttype),
                    UserRole.valueOf(c.get("role", String.class)),
                    ver == null ? 0 : ver.intValue()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }
}
