package com.wastelink.tenant;

import com.wastelink.common.TenantType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TenantRepository extends JpaRepository<Tenant, Long> {
    boolean existsByCreditCode(String creditCode);

    @Query("""
            SELECT t FROM Tenant t
            WHERE (:type IS NULL OR t.type = :type)
              AND (:status IS NULL OR t.status = :status)
              AND (:kw IS NULL OR t.name LIKE CONCAT('%', CAST(:kw AS string), '%'))
            ORDER BY t.id DESC
            """)
    Page<Tenant> search(TenantType type, Tenant.Status status, String kw, Pageable pageable);

    java.util.Optional<Tenant> findByCreditCode(String creditCode);

    long countByStatus(Tenant.Status status);

    @Query("""
            SELECT t FROM Tenant t
            WHERE t.status = com.wastelink.tenant.Tenant.Status.ACTIVE
              AND (:type IS NULL OR t.type = :type)
              AND (:kw IS NULL OR t.name LIKE CONCAT('%', CAST(:kw AS string), '%'))
            ORDER BY t.name
            """)
    List<Tenant> directory(TenantType type, String kw, Pageable pageable);
}
