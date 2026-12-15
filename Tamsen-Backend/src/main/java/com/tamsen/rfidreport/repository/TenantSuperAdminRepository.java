// ================================================================
// FILE: repository/TenantSuperAdminRepository.java  — NEW
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.TenantSuperAdmin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface TenantSuperAdminRepository extends JpaRepository<TenantSuperAdmin, Long> {

    Optional<TenantSuperAdmin> findByTenant_Id(Long tenantId);
    boolean existsByTenant_Id(Long tenantId);

    @Query("""
        SELECT tsa FROM TenantSuperAdmin tsa
        LEFT JOIN FETCH tsa.tenant
        LEFT JOIN FETCH tsa.user
        ORDER BY tsa.createdAt DESC
        """)
    List<TenantSuperAdmin> findAllWithDetails();

    @Query("""
        SELECT tsa FROM TenantSuperAdmin tsa
        LEFT JOIN FETCH tsa.tenant
        LEFT JOIN FETCH tsa.user
        WHERE tsa.tenant.id = :tenantId
        """)
    Optional<TenantSuperAdmin> findByTenantIdWithDetails(@Param("tenantId") Long tenantId);
}