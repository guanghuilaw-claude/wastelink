package com.wastelink.fleet;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    List<Vehicle> findByTenantIdOrderByPlateNo(Long tenantId);

    Optional<Vehicle> findByIdAndTenantId(Long id, Long tenantId);

    boolean existsByTenantIdAndPlateNo(Long tenantId, String plateNo);

    List<Vehicle> findByIdIn(Collection<Long> ids);
}
