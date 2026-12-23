package com.wastelink.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 每次请求校验账号与所属企业仍处于启用状态，且令牌没有因改角色、改密码而作废。 */
@Component
public class ActiveAccountChecker {
    private final JdbcTemplate jdbc;

    public ActiveAccountChecker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isActive(CurrentUser u) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM app_user u LEFT JOIN tenant t ON t.id = u.tenant_id
                WHERE u.id = ? AND u.token_version = ? AND u.enabled AND (u.tenant_id IS NULL OR t.status = 'ACTIVE')
                """, Integer.class, u.userId(), u.tokenVersion());
        return n != null && n > 0;
    }
}
