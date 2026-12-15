package com.wastelink.access;

import com.wastelink.common.BizException;
import com.wastelink.common.UserRole;
import com.wastelink.contract.Contract;
import com.wastelink.security.CurrentUser;
import com.wastelink.security.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 企业内按分配看数据（需求 3.1）的统一入口。 */
@Component
public class ContractAccess {
    private final JdbcTemplate jdbc;

    public ContractAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 当前登录账号的数据范围 */
    public AccessScope scope() {
        CurrentUser u = SecurityUtils.current();
        Long tid = SecurityUtils.tenantId();
        if (u.role() == UserRole.OWNER) {
            return new AccessScope(tid, true, Set.of());
        }
        return new AccessScope(tid, false, new HashSet<>(assignedContracts(u.userId())));
    }

    public List<Long> assignedContracts(Long userId) {
        return jdbc.queryForList("SELECT contract_id FROM contract_assignment WHERE user_id = ?", Long.class, userId);
    }

    /** 本企业是合同一方，且当前账号有权看这份合同 */
    public boolean canSee(Contract c) {
        AccessScope s = scope();
        return c.isParty(s.tenantId()) && s.allows(c.getId());
    }

    /** 看不到时按“不存在”处理 */
    public Contract require(Contract c, String what) {
        if (c == null || !canSee(c)) {
            throw BizException.notFound(what);
        }
        return c;
    }

    public void assign(Long contractId, Long userId, Long tenantId) {
        jdbc.update("""
                INSERT INTO contract_assignment (contract_id, user_id, tenant_id) VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING
                """, contractId, userId, tenantId);
    }
}
