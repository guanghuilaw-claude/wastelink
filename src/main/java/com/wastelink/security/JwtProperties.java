package com.wastelink.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wastelink.jwt")
public record JwtProperties(String secret, int ttlHours) {
}
