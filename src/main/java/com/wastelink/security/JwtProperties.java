package com.wastelink.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param secret HS256 签名密钥，至少 32 字节；生产环境必须通过环境变量 WASTELINK_JWT_SECRET 配置
 * @param ttl    登录有效期
 */
@ConfigurationProperties(prefix = "wastelink.jwt")
public record JwtProperties(String secret, Duration ttl) {

    public JwtProperties {
        if (secret == null || secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("wastelink.jwt.secret 未配置或长度不足 32 字节");
        }
        if (ttl == null) {
            ttl = Duration.ofHours(12);
        }
    }
}
