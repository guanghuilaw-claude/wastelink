package com.wastelink.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    @Test
    void 没设密钥_太短_或用旧的默认值时拒绝启动() {
        for (String secret : new String[]{null, "", "short", "dev-only-secret-change-me-0123456789abcdef"}) {
            assertThatThrownBy(() -> new JwtService(new JwtProperties(secret, 12)))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
        }
    }
}
