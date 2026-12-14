package com.wastelink.fleet;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DriverRepository extends JpaRepository<Driver, Long> {
    List<Driver> findByTenantIdOrderByName(Long tenantId);

    Optional<Driver> findByIdAndTenantId(Long id, Long tenantId);

    List<Driver> findByIdIn(Collection<Long> ids);
}
