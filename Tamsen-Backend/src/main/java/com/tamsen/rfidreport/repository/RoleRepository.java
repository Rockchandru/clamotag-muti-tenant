// ================================================================
// FILE: repository/RoleRepository.java  — FINAL
// ================================================================


package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * RoleRepository — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #4  — findByIdAndTenantId() prevents cross-tenant role access
 *  FIX #19 — company-scoped role queries added
 */
public interface RoleRepository extends JpaRepository<Role, Long> {

    // ── Existing tenant-scoped (kept) ─────────────────────────────────

    List<Role> findAllByTenantId(Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId AND r.status = 'Active'")
    List<Role> findActiveByTenantId(@Param("tenantId") Long tenantId);

    Optional<Role> findByRoleNameAndTenantId(String roleName, Long tenantId);
    boolean existsByRoleNameAndTenantId(String roleName, Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId " +
            "AND r.isSystemRole = false AND r.status = 'Active'")
    List<Role> findAssignableRolesByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT ur.role FROM UserRole ur WHERE ur.user.id = :userId")
    List<Role> findRolesByUserId(@Param("userId") Long userId);

    Optional<Role> findByRoleName(String roleName);

    @Query("SELECT r FROM Role r WHERE r.roleName = :roleName AND r.tenantId IS NULL")
    Optional<Role> findGlobalRoleByName(@Param("roleName") String roleName);

    @Query("SELECT COUNT(r) FROM Role r WHERE r.tenantId = :tenantId")
    long countByTenantId(@Param("tenantId") Long tenantId);

    // ── FIX #4: Ownership-validated lookup ────────────────────────────
    /**
     * Find role by id AND validate it belongs to the given tenant.
     * Prevents a COMPANY_ADMIN in tenant A from referencing a role from tenant B.
     */
    @Query("SELECT r FROM Role r WHERE r.id = :id AND r.tenantId = :tenantId")
    Optional<Role> findByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    // ── FIX #19: Company-scoped role queries ──────────────────────────

    /**
     * Assignable roles for a specific company.
     * Returns BOTH:
     *  - tenant-wide roles   (companyId IS NULL)
     *  - company-specific    (companyId = :companyId)
     * Excludes system roles (SUPERADMIN, MASTERADMIN).
     */
    @Query("""
           SELECT r FROM Role r
           WHERE r.tenantId = :tenantId
             AND (r.companyId IS NULL OR r.companyId = :companyId)
             AND r.status = 'Active'
             AND r.isSystemRole = false
           ORDER BY r.roleName
           """)
    List<Role> findAssignableRolesForCompany(
            @Param("tenantId")  Long tenantId,
            @Param("companyId") Long companyId);

    /**
     * All roles scoped to a specific company (for listing and safe-delete checks).
     */
    @Query("SELECT r FROM Role r WHERE r.companyId = :companyId")
    List<Role> findAllByCompanyId(@Param("companyId") Long companyId);

    /**
     * Count roles scoped to a company — used in safe delete check.
     */
    @Query("SELECT COUNT(r) FROM Role r WHERE r.companyId = :companyId")
    long countByCompanyId(@Param("companyId") Long companyId);

    /**
     * Check existence — prevent duplicate role name within same company scope.
     */
    @Query("""
           SELECT COUNT(r) > 0 FROM Role r
           WHERE r.roleName = :roleName
             AND r.tenantId = :tenantId
             AND (:companyId IS NULL AND r.companyId IS NULL
                  OR r.companyId = :companyId)
           """)
    boolean existsByRoleNameAndTenantIdAndCompanyId(
            @Param("roleName")  String roleName,
            @Param("tenantId")  Long tenantId,
            @Param("companyId") Long companyId);

    // ── FIX #6: Role hierarchy — find system/elevated roles ───────────
    /**
     * Returns all system/elevated role names that COMPANY_ADMIN must not assign.
     * Used in role hierarchy validation.
     */
    @Query("SELECT r.roleName FROM Role r WHERE r.isSystemRole = true")
    List<String> findSystemRoleNames();

    // ── Legacy ────────────────────────────────────────────────────────

    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId OR r.tenantId IS NULL")
    List<Role> findAllByTenantIdOrGlobal(@Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(r) FROM Role r WHERE r.tenantId = :tenantId " +
            "AND r.roleName NOT IN ('SUPERADMIN', 'MASTERADMIN')")
    long countNonSystemByTenantId(@Param("tenantId") Long tenantId);



// ── ADD TO RoleRepository.java ────────────────────────────────────────

    // Search globally
    @Query("SELECT r FROM Role r WHERE "
            + "LOWER(r.roleName) LIKE :kw "
            + "AND (:status IS NULL OR r.status = :status)")
    Page<Role> searchGlobal(
            @Param("kw")     String kw,
            @Param("status") String status,
            Pageable pageable);

    // Search within a tenant
    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId "
            + "AND LOWER(r.roleName) LIKE :kw "
            + "AND (:status IS NULL OR r.status = :status)")
    Page<Role> searchByTenant(
            @Param("kw")       String kw,
            @Param("tenantId") Long   tenantId,
            @Param("status")   String status,
            Pageable pageable);

}









/*   recent update code
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role, Long> {

    List<Role> findAllByTenantId(Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId AND r.status = 'Active'")
    List<Role> findActiveByTenantId(@Param("tenantId") Long tenantId);

    Optional<Role> findByRoleNameAndTenantId(String roleName, Long tenantId);
    boolean existsByRoleNameAndTenantId(String roleName, Long tenantId);

    // Assignable = not system role, Active
    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId AND r.isSystemRole = false AND r.status = 'Active'")
    List<Role> findAssignableRolesByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT ur.role FROM UserRole ur WHERE ur.user.id = :userId")
    List<Role> findRolesByUserId(@Param("userId") Long userId);

    // Legacy
    Optional<Role> findByRoleName(String roleName);

    @Query(value = "SELECT role_name FROM roles", nativeQuery = true)
    List<String> findRoleNames();

    // MASTERADMIN global role (tenant_id IS NULL)
    @Query("SELECT r FROM Role r WHERE r.roleName = :roleName AND r.tenantId IS NULL")
    Optional<Role> findGlobalRoleByName(@Param("roleName") String roleName);

    // Dependency check (tenant delete)
    @Query("SELECT COUNT(r) FROM Role r WHERE r.tenantId = :tenantId")
    long countByTenantId(@Param("tenantId") Long tenantId);

    // Legacy with tenant fallback
    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId OR r.tenantId IS NULL")
    List<Role> findAllByTenantIdOrGlobal(@Param("tenantId") Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.roleName = :roleName AND (r.tenantId = :tenantId OR r.tenantId IS NULL)")
    Optional<Role> findByRoleNameAndTenantIdOrGlobal(@Param("roleName") String roleName, @Param("tenantId") Long tenantId);
}


*/





















/*
package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.tamsen.rfidreport.model.Role;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role,Long> {

    Optional<Role> findByRoleName(String roleName);

    @Query(value = "select role_name from roles",nativeQuery = true)
    List<String> findRoleNames();

    // NEW: fetch roles assigned to a user via user_roles table

    @Query("select ur.role from UserRole ur where ur.user.id = :userId")
    List<Role> findRolesByUserId(@Param("userId") Long userId);


    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId OR r.tenantId IS NULL")
    List<Role> findAllByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.roleName = :roleName AND (r.tenantId = :tenantId OR r.tenantId IS NULL)")
    Optional<Role> findByRoleNameAndTenantId(@Param("roleName") String roleName, @Param("tenantId") Long tenantId);

    @Query("SELECT r FROM Role r WHERE r.tenantId = :tenantId AND r.status = 'Active'")
    List<Role> findActiveByTenantId(@Param("tenantId") Long tenantId);
}

*/
