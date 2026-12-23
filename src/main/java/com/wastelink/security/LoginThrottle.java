package com.wastelink.security;

import com.wastelink.common.BizException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * 限制密码尝试次数：15 分钟内，同一账号在同一来源地址最多错 5 次，同一账号合计 30 次，同一来源地址合计 100 次。
 * 计数放在内存里，单实例部署够用，重启后清零。
 */
@Component
public class LoginThrottle {
    static final int PER_USER_AND_IP = 5;
    static final int PER_USER = 30;
    static final int PER_IP = 100;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private record Counter(int count, Instant since) {
    }

    private final Map<String, Counter> counters = new HashMap<>();

    /**
     * 每次核对密码之前调用：先记一次再核对，同时发来的请求也绕不过上限；密码正确后调用 {@link #succeeded} 撤销。
     * 超过上限时抛出 429。
     */
    public synchronized void attempt(String username, String ip) {
        Instant now = Instant.now();
        if (counters.size() > 10_000) {
            counters.values().removeIf(c -> expired(c, now));
        }
        check(both(username, ip), PER_USER_AND_IP, now);
        check(user(username), PER_USER, now);
        check(address(ip), PER_IP, now);
        add(both(username, ip), 1, now);
        add(user(username), 1, now);
        add(address(ip), 1, now);
    }

    public synchronized void succeeded(String username, String ip) {
        Instant now = Instant.now();
        counters.remove(both(username, ip));
        add(user(username), -1, now);
        add(address(ip), -1, now);
    }

    /** 负责人重置密码后立即解除该账号的限制 */
    public synchronized void unlock(String username) {
        counters.remove(user(username));
        counters.keySet().removeIf(k -> k.startsWith("b\n" + clip(username) + "\n"));
    }

    private void check(String key, int max, Instant now) {
        Counter c = counters.get(key);
        if (c != null && !expired(c, now) && c.count() >= max) {
            long minutes = Duration.between(now, c.since().plus(WINDOW)).toSeconds() / 60 + 1;
            throw new BizException(HttpStatus.TOO_MANY_REQUESTS, "密码错误次数过多，请 " + minutes + " 分钟后再试");
        }
    }

    private void add(String key, int delta, Instant now) {
        Counter c = counters.get(key);
        if (c == null || expired(c, now)) {
            c = new Counter(0, now);
        }
        int n = c.count() + delta;
        if (n <= 0) {
            counters.remove(key);
        } else {
            counters.put(key, new Counter(n, c.since()));
        }
    }

    private static boolean expired(Counter c, Instant now) {
        return !now.isBefore(c.since().plus(WINDOW));
    }

    /** 用户名最长 50；超长的输入截断，避免占内存 */
    private static String clip(String username) {
        return username.length() > 50 ? username.substring(0, 50) : username;
    }

    private static String both(String username, String ip) {
        return "b\n" + clip(username) + "\n" + ip;
    }

    private static String user(String username) {
        return "u\n" + clip(username);
    }

    private static String address(String ip) {
        return "i\n" + ip;
    }
}
