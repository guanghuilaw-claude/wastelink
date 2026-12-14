package com.wastelink.tenant;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByRole(UserRole role);

    List<AppUser> findByTenantIdOrderById(Long tenantId);

    Optional<AppUser> findByIdAndTenantId(Long id, Long tenantId);

    long countByTenantIdAndRoleAndEnabledTrue(Long tenantId, UserRole role);
}
