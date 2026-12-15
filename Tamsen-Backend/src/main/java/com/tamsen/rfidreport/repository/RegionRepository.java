package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Region;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * RegionRepository — all queries for the Region layer.
 *
 * Used by:
 *  RegionService  — CRUD operations
 *  TenantService  — deleteTenant() dependency check
 */
public interface RegionRepository extends JpaRepository<Region, Long> {

    // ── Tenant-scoped list ────────────────────────────────────────────

    @Query("""
           SELECT r FROM Region r
           WHERE r.tenant.id = :tenantId
             AND r.deletedAt IS NULL
           ORDER BY r.regionName ASC
           """)
    List<Region> findActiveByTenantId(@Param("tenantId") Long tenantId);

    @Query("""
           SELECT r FROM Region r
           WHERE r.tenant.id = :tenantId
           ORDER BY r.regionName ASC
           """)
    List<Region> findAllByTenantId(@Param("tenantId") Long tenantId);

    // ── Single record — safe lookups ──────────────────────────────────

    /**
     * Ownership-validated fetch — validates region belongs to the tenant.
     * Always use this instead of findById() to prevent cross-tenant access.
     */
    @Query("""
           SELECT r FROM Region r
           WHERE r.id = :id
             AND r.tenant.id = :tenantId
             AND r.deletedAt IS NULL
           """)
    Optional<Region> findActiveByIdAndTenantId(
            @Param("id")       Long id,
            @Param("tenantId") Long tenantId);

    @Query("SELECT r FROM Region r WHERE r.id = :id AND r.deletedAt IS NULL")
    Optional<Region> findActiveById(@Param("id") Long id);

    // ── Uniqueness checks ─────────────────────────────────────────────

    boolean existsByRegionCodeAndTenant_Id(String regionCode, Long tenantId);

    boolean existsByRegionNameAndTenant_Id(String regionName, Long tenantId);

    @Query("""
           SELECT COUNT(r) > 0 FROM Region r
           WHERE r.regionCode = :regionCode
             AND r.tenant.id = :tenantId
             AND r.id <> :excludeId
             AND r.deletedAt IS NULL
           """)
    boolean existsByRegionCodeAndTenantIdExcludingId(
            @Param("regionCode") String regionCode,
            @Param("tenantId")   Long tenantId,
            @Param("excludeId")  Long excludeId);

    // ── Dependency counts (for safe delete) ───────────────────────────

    /**
     * Count active regions under a tenant.
     * Used in TenantService.deleteTenant() safe delete check.
     */
    @Query("""
           SELECT COUNT(r) FROM Region r
           WHERE r.tenant.id = :tenantId
             AND r.deletedAt IS NULL
           """)
    long countActiveByTenantId(@Param("tenantId") Long tenantId);

    /**
     * Count active companies linked to a region.
     * Used in RegionService.deleteRegion() safe delete check.
     * Cannot delete a region if companies still reference it.
     */
    @Query("""
           SELECT COUNT(c) FROM Company c
           WHERE c.region.id = :regionId
             AND c.deletedAt IS NULL
             AND c.status = 'ACTIVE'
           """)
    long countActiveCompaniesByRegionId(@Param("regionId") Long regionId);

    // ── Global (MASTERADMIN) ──────────────────────────────────────────

    @Query("""
           SELECT r FROM Region r
           WHERE r.deletedAt IS NULL
           ORDER BY r.tenant.id, r.regionName ASC
           """)
    List<Region> findAllActive();



// ── ADD TO RegionRepository.java ──────────────────────────────────────

    // Search globally
    @Query("SELECT r FROM Region r WHERE r.deletedAt IS NULL "
            + "AND (LOWER(r.regionName) LIKE :kw OR LOWER(r.regionCode) LIKE :kw) "
            + "AND (:status IS NULL OR r.status = :status)")
    Page<Region> searchGlobal(
            @Param("kw")     String kw,
            @Param("status") String status,
            Pageable pageable);

    // Search within a tenant
    @Query("SELECT r FROM Region r WHERE r.tenant.id = :tenantId "
            + "AND r.deletedAt IS NULL "
            + "AND (LOWER(r.regionName) LIKE :kw OR LOWER(r.regionCode) LIKE :kw) "
            + "AND (:status IS NULL OR r.status = :status)")
    Page<Region> searchByTenant(
            @Param("kw")       String kw,
            @Param("tenantId") Long   tenantId,
            @Param("status")   String status,
            Pageable pageable);

}