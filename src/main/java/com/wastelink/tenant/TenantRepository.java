package com.wastelink.tenant;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    boolean existsByCreditCode(String creditCode);

    @Query("""
            select t from Tenant t
            where t.status = com.wastelink.tenant.TenantStatus.ACTIVE
              and (:type is null or t.type = :type)
              and (:keyword is null or t.name like concat('%', cast(:keyword as string), '%'))
            order by t.name
            """)
    List<Tenant> searchActive(@Param("type") TenantType type, @Param("keyword") String keyword, Pageable pageable);

    @Query("""
            select t from Tenant t
            where (:type is null or t.type = :type)
              and (:status is null or t.status = :status)
              and (:keyword is null or t.name like concat('%', cast(:keyword as string), '%')
                   or t.creditCode = :keyword)
            """)
    Page<Tenant> searchAll(@Param("type") TenantType type, @Param("status") TenantStatus status,
                           @Param("keyword") String keyword, Pageable pageable);
}
