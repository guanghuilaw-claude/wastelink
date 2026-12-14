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
    private final SecretKey key;
    private final Duration ttl;

    public JwtService(JwtProperties props) {
        if (props.secret() == null || props.secret().length() < 32) {
            throw new IllegalStateException("wastelink.jwt.secret 至少需要 32 个字符");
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
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)));
        if (u.tenantId() != null) {
            b.claim("tid", u.tenantId()).claim("ttype", u.tenantType().name());
        }
        return b.signWith(key).compact();
    }

    public Optional<CurrentUser> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            Number tid = c.get("tid", Number.class);
            String ttype = c.get("ttype", String.class);
            return Optional.of(new CurrentUser(
                    Long.valueOf(c.getSubject()),
                    c.get("username", String.class),
                    tid == null ? null : tid.longValue(),
                    ttype == null ? null : TenantType.valueOf(ttype),
                    UserRole.valueOf(c.get("role", String.class))));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }
}
