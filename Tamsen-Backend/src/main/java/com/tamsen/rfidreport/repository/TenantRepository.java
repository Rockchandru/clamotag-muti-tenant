// ================================================================
// FILE: repository/TenantRepository.java  — FINAL (keep existing)
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Tenant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    boolean existsByTenantCode(String tenantCode);
    boolean existsByClientCode(String clientCode);
    Optional<Tenant> findByTenantCode(String tenantCode);
    Optional<Tenant> findByClientCode(String clientCode);

    @Query("SELECT t FROM Tenant t WHERE t.deletedAt IS NULL ORDER BY t.hospitalName ASC")
    List<Tenant> findAllActive();

    @Query("SELECT t FROM Tenant t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveById(@Param("id") Long id);

    @Query("SELECT t FROM Tenant t WHERE t.clientCode = :cc AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveByClientCode(@Param("cc") String cc);


    // Add to TenantRepository.java:
    @Query("SELECT t FROM Tenant t WHERE t.status = 'ACTIVE' ORDER BY t.hospitalName ASC")
    Page<Tenant> findAllActivePaginated(Pageable pageable);

    @Query("SELECT DISTINCT t.clientCode FROM Tenant t " +
            "WHERE t.deletedAt IS NULL AND UPPER(t.status) = 'ACTIVE' " +
            "AND t.clientCode IS NOT NULL AND TRIM(t.clientCode) <> '' " +
            "AND UPPER(t.clientCode) <> 'MASTER' ORDER BY t.clientCode")
    List<String> findAllActiveClientCodes();
}


















/*
package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface TenantRepository extends JpaRepository<Tenant, Long> {


    boolean existsByTenantCode(String tenantCode);
    Optional<Tenant> findByTenantCode(String tenantCode);
    Optional<Tenant> findByClientCode(String clientCode);   // for login clientCode validation

    @Query("SELECT t FROM Tenant t WHERE t.deletedAt IS NULL ORDER BY t.hospitalName ASC")
    List<Tenant> findAllActive();

    @Query("SELECT t FROM Tenant t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveById(@Param("id") Long id);

    @Query("SELECT t FROM Tenant t WHERE t.clientCode = :cc AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveByClientCode(@Param("cc") String cc);
}
*/



























/*

 // 22/04

    boolean existsByTenantCode(String tenantCode);

    @Query("SELECT t FROM Tenant t WHERE t.deletedAt IS NULL ORDER BY t.createdAt DESC")
    List<Tenant> findAllActive();

    @Query("SELECT t FROM Tenant t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveById(@Param("id") Long id);

    Optional<Tenant> findByTenantCode(String tenantCode);*/





















/*

    Optional<Tenant> findByTenantCode(String tenantCode);

    boolean existsByTenantCode(String tenantCode);

    */
/** All active (non-deleted) tenants. *//*

    @Query("SELECT t FROM Tenant t WHERE t.deletedAt IS NULL ORDER BY t.hospitalName")
    List<Tenant> findAllActive();

    */
/** Find by id only if not soft-deleted. *//*

    @Query("SELECT t FROM Tenant t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<Tenant> findActiveById(@Param("id") Long id);



}*/
