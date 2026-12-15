package com.wastelink.user;

import com.wastelink.common.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    void deleteByTenantId(Long tenantId);

    Optional<AppUser> findByUsername(String username);

    boolean existsByUsername(String username);

    Optional<AppUser> findByWxOpenid(String wxOpenid);

    boolean existsByRole(UserRole role);

    List<AppUser> findByTenantIdOrderById(Long tenantId);

    long countByTenantIdAndRoleAndEnabledTrue(Long tenantId, UserRole role);
}
