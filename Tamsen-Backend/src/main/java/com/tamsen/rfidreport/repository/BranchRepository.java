// ================================================================
// FILE: repository/BranchRepository.java  — FINAL (keep existing)
// ================================================================

package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Branch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * BranchRepository — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #3  — findById replaced with ownership-validated composite key queries
 *  FIX #8  — all queries now filter on deletedAt IS NULL (proper soft delete)
 *  FIX #14 — paginated list queries added
 */
public interface BranchRepository extends JpaRepository<Branch, Long> {

    // ─────────────────────────────────────────────────────────────────
    // FIX #3: Ownership-validated lookups — NEVER use bare findById()
    // All fetch queries include tenant_id AND company_id checks
    // ─────────────────────────────────────────────────────────────────

    /**
     * Safe fetch: validates branch belongs to tenant AND company.
     * Use this everywhere instead of findById().
     */
    /*@Query("""
           SELECT b FROM Branch b
           WHERE b.id = :id
             AND b.tenant.id = :tenantId
             AND b.company.id = :companyId
             AND b.deletedAt IS NULL
           """)
    Optional<Branch> findByIdAndTenantIdAndCompanyId(
            @Param("id")        Long id,
            @Param("tenantId")  Long tenantId,
            @Param("companyId") Long companyId);
*/
    /**
     * Safe fetch for SUPERADMIN (company not required, but tenant enforced).
     */
   /* @Query("""
           SELECT b FROM Branch b
           WHERE b.id = :id
             AND b.tenant.id = :tenantId
             AND b.deletedAt IS NULL
           """)
    Optional<Branch> findByIdAndTenantId(
            @Param("id")       Long id,
            @Param("tenantId") Long tenantId);*/

    /**
     * Safe fetch for MASTERADMIN only (no tenant/company restriction).
     * FIX #3 — even MASTERADMIN uses this to confirm record exists and is not deleted.
     */
    /*@Query("SELECT b FROM Branch b WHERE b.id = :id AND b.deletedAt IS NULL")
    Optional<Branch> findActiveById(@Param("id") Long id);
*/
    // ─────────────────────────────────────────────────────────────────
    // FIX #8: All list queries filter deletedAt IS NULL
    // ─────────────────────────────────────────────────────────────────

    /**
     * All active branches for a company (primary query for COMPANY_ADMIN).
     */
    /*@Query("""
           SELECT b FROM Branch b
           WHERE b.company.id = :companyId
             AND b.status = 'ACTIVE'
             AND b.deletedAt IS NULL
           ORDER BY b.branchName
           """)
    List<Branch> findActiveByCompanyId(@Param("companyId") Long companyId);
*/
    /**
     * FIX #14: Paginated active branches for a company.
     */
   /* @Query("""
           SELECT b FROM Branch b
           WHERE b.company.id = :companyId
             AND b.status = 'ACTIVE'
             AND b.deletedAt IS NULL
           """)
    Page<Branch> findActiveByCompanyId(
            @Param("companyId") Long companyId,
            Pageable pageable);*/

    /**
     * All branches for a tenant (legacy — kept for backward compat).
     * FIX #8 — now filters deletedAt.
     */
    @Query("""
           SELECT b FROM Branch b
           WHERE b.tenant.id = :tenantId
             AND b.deletedAt IS NULL
           ORDER BY b.branchName
           """)
    List<Branch> findAllByTenantId(@Param("tenantId") Long tenantId);

    /**
     * All branches globally (MASTERADMIN only).
     * FIX #8 — filters deletedAt.
     */
    @Query("SELECT b FROM Branch b WHERE b.deletedAt IS NULL ORDER BY b.tenant.id, b.branchName")
    List<Branch> findAllActive();

    /**
     * FIX #14: Paginated branch list for tenant (SUPERADMIN).
     */
    @Query("""
           SELECT b FROM Branch b
           WHERE b.tenant.id = :tenantId
             AND b.deletedAt IS NULL
           """)
    Page<Branch> findAllByTenantId(
            @Param("tenantId") Long tenantId,
            Pageable pageable);

    // ─────────────────────────────────────────────────────────────────
    // Existence and count checks
    // ─────────────────────────────────────────────────────────────────

   // boolean existsByBranchNameAndCompany_Id(String branchName, Long companyId);

    boolean existsByBranchNameAndTenant_Id(String branchName, Long tenantId);

    /**
     * Count active branches under a company — used in company safe-delete check.
     */
    /*@Query("""
           SELECT COUNT(b) FROM Branch b
           WHERE b.company.id = :companyId
             AND b.status = 'ACTIVE'
             AND b.deletedAt IS NULL
           """)
    long countActiveByCompanyId(@Param("companyId") Long companyId);
*/
    /**
     * Count all branches under a tenant — used in tenant safe-delete check.
     */
    /*@Query("SELECT COUNT(b) FROM Branch b WHERE b.tenant.id = :tenantId AND b.deletedAt IS NULL")
    long countByTenantId(@Param("tenantId") Long tenantId);
*/
    @Query("SELECT COUNT(b) FROM Branch b WHERE b.company.id = :companyId")
    long countByCompanyId(@Param("companyId") Long companyId);


    // Add to BranchRepository.java:
    @Query("SELECT b FROM Branch b WHERE b.company.id = :companyId "
            + "AND b.status = 'ACTIVE' AND b.deletedAt IS NULL "
            + "ORDER BY b.branchName ASC")
    Page<Branch> findActiveByCompanyId(
            @Param("companyId") Long companyId, Pageable pageable);

    // Also add this non-paginated version used by getBranchesByCompany():
    @Query("SELECT b FROM Branch b WHERE b.company.id = :companyId "
            + "AND b.status = 'ACTIVE' AND b.deletedAt IS NULL")
    List<Branch> findActiveByCompanyId(@Param("companyId") Long companyId);

    // Ownership-safe fetch used by updateBranchGlobal and deleteBranchSafe:
    @Query("SELECT b FROM Branch b WHERE b.id = :branchId AND b.deletedAt IS NULL")
    Optional<Branch> findActiveById(@Param("branchId") Long branchId);

    @Query("SELECT b FROM Branch b WHERE b.id = :branchId "
            + "AND b.tenant.id = :tenantId AND b.deletedAt IS NULL")
    Optional<Branch> findByIdAndTenantId(
            @Param("branchId")  Long branchId,
            @Param("tenantId")  Long tenantId);

    @Query("SELECT b FROM Branch b WHERE b.id = :branchId "
            + "AND b.tenant.id = :tenantId AND b.company.id = :companyId "
            + "AND b.deletedAt IS NULL")
    Optional<Branch> findByIdAndTenantIdAndCompanyId(
            @Param("branchId")  Long branchId,
            @Param("tenantId")  Long tenantId,
            @Param("companyId") Long companyId);

    @Query("SELECT COUNT(b) FROM Branch b WHERE b.company.id = :companyId "
            + "AND b.status = 'ACTIVE' AND b.deletedAt IS NULL")
    long countActiveByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT COUNT(b) FROM Branch b WHERE b.tenant.id = :tenantId "
            + "AND b.deletedAt IS NULL")
    long countByTenantId(@Param("tenantId") Long tenantId);

    boolean existsByBranchNameAndCompany_Id(String branchName, Long companyId);


    // ── ADD TO BranchRepository.java ──────────────────────────────────────

    // Search globally (MASTERADMIN)
    @Query("SELECT b FROM Branch b WHERE b.deletedAt IS NULL "
            + "AND (LOWER(b.branchName) LIKE :kw OR LOWER(b.city) LIKE :kw) "
            + "AND (:status IS NULL OR b.status = :status)")
    Page<Branch> searchGlobal(
            @Param("kw")     String kw,
            @Param("status") String status,
            Pageable pageable);

    // Search within a tenant
    @Query("SELECT b FROM Branch b WHERE b.tenant.id = :tenantId "
            + "AND b.deletedAt IS NULL "
            + "AND (LOWER(b.branchName) LIKE :kw OR LOWER(b.city) LIKE :kw) "
            + "AND (:status IS NULL OR b.status = :status)")
    Page<Branch> searchByTenant(
            @Param("kw")       String kw,
            @Param("tenantId") Long   tenantId,
            @Param("status")   String status,
            Pageable pageable);

    // Search within a company
    @Query("SELECT b FROM Branch b WHERE b.company.id = :companyId "
            + "AND b.deletedAt IS NULL "
            + "AND (LOWER(b.branchName) LIKE :kw OR LOWER(b.city) LIKE :kw) "
            + "AND (:status IS NULL OR b.status = :status)")
    Page<Branch> searchByCompany(
            @Param("kw")        String kw,
            @Param("companyId") Long   companyId,
            @Param("status")    String status,
            Pageable pageable);


}















/*              recend update code backup
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Branch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {


     */
/*
    @Query("SELECT b FROM Branch b WHERE b.tenant.id = :tenantId AND b.status = 'ACTIVE' ORDER BY b.branchName")
    List<Branch> findAllByTenantId(@Param("tenantId") Long tenantId);*//*


    @Query("SELECT b FROM Branch b WHERE b.id = :id AND b.tenant.id = :tenantId")
    Optional<Branch> findByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    boolean existsByBranchNameAndTenant_Id(String branchName, Long tenantId);

    // Dependency check (tenant delete)
    @Query("SELECT COUNT(b) FROM Branch b WHERE b.tenant.id = :tenantId")
    long countByTenantId(@Param("tenantId") Long tenantId);

*/
/*

    @Query("SELECT b FROM Branch b WHERE b.tenant.id = :tenantId ORDER BY b.branchName")
    List<Branch> findAllByTenantId(@Param("tenantId") Long tenantId);
*//*


    @Query("SELECT b FROM Branch b WHERE b.tenant.id = :tenantId")
    List<Branch> findAllByTenantId(@Param("tenantId") Long tenantId);


}
*/















/*
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Branch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {

    @Query("SELECT b FROM Branch b WHERE b.tenant.id = :tenantId AND b.status = 'ACTIVE' ORDER BY b.branchName")
    List<Branch> findAllByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT b FROM Branch b WHERE b.id = :id AND b.tenant.id = :tenantId")
    Optional<Branch> findByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    boolean existsByBranchNameAndTenant_Id(String branchName, Long tenantId);
}*/
