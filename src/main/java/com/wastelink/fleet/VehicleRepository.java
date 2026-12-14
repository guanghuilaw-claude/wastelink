package com.wastelink.fleet;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    List<Vehicle> findByTenantIdOrderByPlateNo(Long tenantId);

    Optional<Vehicle> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Vehicle> findByTenantIdAndPlateNo(Long tenantId, String plateNo);

    boolean existsByTenantIdAndPlateNo(Long tenantId, String plateNo);

    List<Vehicle> findByIdIn(Collection<Long> ids);
}
