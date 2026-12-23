package com.wastelink.security;

import com.wastelink.common.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginThrottleTest {
    private final LoginThrottle throttle = new LoginThrottle();

    private void fail(String user, String ip, int times) {
        for (int i = 0; i < times; i++) {
            throttle.attempt(user, ip);
        }
    }

    private void blocked(String user, String ip) {
        assertThatThrownBy(() -> throttle.attempt(user, ip)).isInstanceOf(BizException.class)
                .hasMessageContaining("分钟后再试");
    }

    private void allowed(String user, String ip) {
        assertThatCode(() -> throttle.attempt(user, ip)).doesNotThrowAnyException();
    }

    @Test
    void 同一来源错5次后锁定_其他来源的本人不受影响() {
        fail("u", "1.1.1.1", 5);
        blocked("u", "1.1.1.1");
        allowed("u", "2.2.2.2");
        allowed("other", "1.1.1.1");
    }

    @Test
    void 密码正确后清零_不占来源的额度() {
        for (int i = 0; i < 200; i++) {
            throttle.attempt("u", "1.1.1.1");
            throttle.succeeded("u", "1.1.1.1");
        }
        fail("u", "1.1.1.1", 5);
        blocked("u", "1.1.1.1");
    }

    @Test
    void 换着来源猜同一账号_合计30次锁定_重置密码后解除() {
        for (int i = 0; i < 30; i++) {
            fail("u", "ip" + i, 1);
        }
        blocked("u", "new-ip");
        throttle.unlock("u");
        allowed("u", "new-ip");
    }

    @Test
    void 同一来源换着账号猜_合计100次锁定() {
        for (int i = 0; i < 100; i++) {
            fail("u" + i, "1.1.1.1", 1);
        }
        blocked("fresh", "1.1.1.1");
    }
}
