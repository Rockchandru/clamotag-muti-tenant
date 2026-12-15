package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Company;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {

    // ── Tenant-scoped lookups ─────────────────────────────────────────

    List<Company> findAllByTenant_Id(Long tenantId);

    @Query("SELECT c FROM Company c WHERE c.tenant.id = :tenantId AND c.deletedAt IS NULL ORDER BY c.companyName ASC")
    List<Company> findActiveByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT c FROM Company c WHERE c.id = :id AND c.tenant.id = :tenantId AND c.deletedAt IS NULL")
    Optional<Company> findActiveByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Query("SELECT c FROM Company c WHERE c.id = :id AND c.deletedAt IS NULL")
    Optional<Company> findActiveById(@Param("id") Long id);

    boolean existsByCompanyCodeAndTenant_Id(String companyCode, Long tenantId);

    boolean existsByCompanyNameAndTenant_Id(String companyName, Long tenantId);

    // ── Dependency checks (used before deleting a tenant) ─────────────

    @Query("SELECT COUNT(c) FROM Company c WHERE c.tenant.id = :tenantId AND c.deletedAt IS NULL")
    long countActiveByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(c) FROM Company c WHERE c.tenant.id = :tenantId")
    long countByTenantId(@Param("tenantId") Long tenantId);

    // ── Global (MASTERADMIN) ──────────────────────────────────────────

    @Query("SELECT c FROM Company c WHERE c.deletedAt IS NULL ORDER BY c.tenant.id, c.companyName ASC")
    List<Company> findAllActive();

    // ── NEW: Region-scoped queries ────────────────────────────────────

    /**
     * List all active companies under a specific region.
     * Used by RegionService.getCompaniesByRegion()
     * and RegionController GET /{regionId}/companies
     */
    @Query("""
            SELECT c FROM Company c
            WHERE c.region.id = :regionId
              AND c.deletedAt IS NULL
              AND c.status = 'ACTIVE'
            ORDER BY c.companyName ASC
            """)
    List<Company> findActiveByRegionId(@Param("regionId") Long regionId);

    /**
     * All companies under a region including inactive ones.
     */
    @Query("""
            SELECT c FROM Company c
            WHERE c.region.id = :regionId
              AND c.deletedAt IS NULL
            ORDER BY c.companyName ASC
            """)
    List<Company> findAllByRegionId(@Param("regionId") Long regionId);

    /**
     * Ownership-validated fetch by region.
     * Validates company belongs to the given region AND tenant.
     */
    @Query("""
            SELECT c FROM Company c
            WHERE c.id = :id
              AND c.region.id = :regionId
              AND c.tenant.id = :tenantId
              AND c.deletedAt IS NULL
            """)
    Optional<Company> findActiveByIdAndRegionIdAndTenantId(
            @Param("id")       Long id,
            @Param("regionId") Long regionId,
            @Param("tenantId") Long tenantId);

    /**
     * Count active companies under a region.
     * Used in RegionService.deleteRegion() safe delete check.
     */
    @Query("""
            SELECT COUNT(c) FROM Company c
            WHERE c.region.id = :regionId
              AND c.deletedAt IS NULL
              AND c.status = 'ACTIVE'
            """)
    long countActiveByRegionId(@Param("regionId") Long regionId);

    /**
     * Find companies for a region within a tenant.
     * Used when listing companies filtered by both tenant and region.
     */
    @Query("""
            SELECT c FROM Company c
            WHERE c.tenant.id = :tenantId
              AND c.region.id = :regionId
              AND c.deletedAt IS NULL
            ORDER BY c.companyName ASC
            """)
    List<Company> findActiveByTenantIdAndRegionId(
            @Param("tenantId") Long tenantId,
            @Param("regionId") Long regionId);

    /**
     * Find companies with no region (legacy companies not yet assigned to a region).
     */
    @Query("""
            SELECT c FROM Company c
            WHERE c.tenant.id = :tenantId
              AND c.region IS NULL
              AND c.deletedAt IS NULL
            ORDER BY c.companyName ASC
            """)
    List<Company> findUnassignedByTenantId(@Param("tenantId") Long tenantId);



    // Add to CompanyRepository.java:
    @Query("SELECT c FROM Company c WHERE c.tenant.id = :tenantId "
            + "AND c.status = 'ACTIVE' AND c.deletedAt IS NULL")
    Page<Company> findActiveByTenantIdPaginated(
            @Param("tenantId") Long tenantId, Pageable pageable);

    @Query("SELECT c FROM Company c WHERE c.tenant.id = :tenantId "
            + "AND c.region.id = :regionId "
            + "AND c.status = 'ACTIVE' AND c.deletedAt IS NULL")
    Page<Company> findActiveByTenantIdAndRegionIdPaginated(
            @Param("tenantId")  Long tenantId,
            @Param("regionId")  Long regionId,
            Pageable pageable);



    // ── ADD TO CompanyRepository.java ─────────────────────────────────────

    // Search globally (MASTERADMIN)
    @Query("SELECT c FROM Company c WHERE c.deletedAt IS NULL "
            + "AND (LOWER(c.companyName) LIKE :kw OR LOWER(c.companyCode) LIKE :kw) "
            + "AND (:status IS NULL OR c.status = :status)")
    Page<Company> searchGlobal(
            @Param("kw")     String kw,
            @Param("status") String status,
            Pageable pageable);

    // Search within a tenant
    @Query("SELECT c FROM Company c WHERE c.tenant.id = :tenantId "
            + "AND c.deletedAt IS NULL "
            + "AND (LOWER(c.companyName) LIKE :kw OR LOWER(c.companyCode) LIKE :kw) "
            + "AND (:status IS NULL OR c.status = :status)")
    Page<Company> searchByTenant(
            @Param("kw")       String kw,
            @Param("tenantId") Long   tenantId,
            @Param("status")   String status,
            Pageable pageable);

}
