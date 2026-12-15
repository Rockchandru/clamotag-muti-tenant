
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.tenant t
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role
            WHERE u.deletedAt IS NULL
              AND u.userType <> 'MASTERADMIN'
              AND (:clientCode IS NULL OR :clientCode = '' OR t.clientCode = :clientCode)
            ORDER BY u.createdAt DESC
            """)
    List<User> findAllUsersInClientScope(@Param("clientCode") String clientCode);

    Optional<User> findByEmail(String email);

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    // ── Login: load user with roles eagerly ──────────────────────────
    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN FETCH r.rolePermissions rp
            LEFT JOIN FETCH rp.permission
            LEFT JOIN u.staff s
            WHERE u.email = :identifier
              AND u.deletedAt IS NULL
            """)
    Optional<User> findByEmailForLogin(@Param("identifier") String identifier);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN FETCH r.rolePermissions rp
            LEFT JOIN FETCH rp.permission
            LEFT JOIN u.staff s
            WHERE u.username = :identifier
              AND u.deletedAt IS NULL
            """)
    Optional<User> findByUsernameForLogin(@Param("identifier") String identifier);

    // ── Login with clientCode validation (regular USER) ───────────────
    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN FETCH r.rolePermissions rp
            LEFT JOIN FETCH rp.permission
            LEFT JOIN u.staff s
            WHERE u.email = :email
              AND (u.isSuperAdmin = true OR :clientCode IS NULL OR s.clientCode = :clientCode)
              AND u.deletedAt IS NULL
            """)
    Optional<User> findByEmailWithRolesAndPermissions(
            @Param("email") String email,
            @Param("clientCode") String clientCode);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN FETCH r.rolePermissions rp
            LEFT JOIN FETCH rp.permission
            LEFT JOIN u.staff s
            WHERE u.username = :username
              AND (u.isSuperAdmin = true OR :clientCode IS NULL OR s.clientCode = :clientCode)
              AND u.deletedAt IS NULL
            """)
    Optional<User> findByUsernameWithRolesAndPermissions(
            @Param("username") String username,
            @Param("clientCode") String clientCode);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles ur LEFT JOIN FETCH ur.role WHERE u.username = :username")
    Optional<User> findByUsernameWithRoles(@Param("username") String username);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles WHERE u.id = :id")
    Optional<User> findByIdWithRoles(@Param("id") Long id);

    // ── Tenant-scoped: regular USERS only (not SUPERADMIN) ───────────
    /*@Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.tenant t
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN u.staff s
        WHERE u.tenant.id = :tenantId
          AND u.userType = 'USER'
          AND u.deletedAt IS NULL
        ORDER BY u.createdAt DESC
        """)
    List<User> findAllUsersByTenantId(@Param("tenantId") Long tenantId);
*/


    @Query("""
                SELECT DISTINCT u FROM User u
                LEFT JOIN FETCH u.tenant t
                LEFT JOIN FETCH u.userRoles ur
                LEFT JOIN ur.role r
                LEFT JOIN u.staff s
                WHERE u.tenant.id = :tenantId
                  AND (u.userType = 'USER' OR u.userType IS NULL)
                  AND u.deletedAt IS NULL
                ORDER BY u.createdAt DESC
            """)
    List<User> findAllUsersByTenantId(@Param("tenantId") Long tenantId);


    // ── Legacy (backward compat) ──────────────────────────────────────
    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.tenant t
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN u.staff s
            WHERE u.tenant.id = :tenantId
              AND (:clientCode IS NULL OR s.clientCode = :clientCode)
              AND u.userType = 'USER'
              AND u.deletedAt IS NULL
            ORDER BY u.createdAt DESC
            """)
    List<User> findAllByTenantIdAndClientCode(
            @Param("tenantId") Long tenantId,
            @Param("clientCode") String clientCode);

    @Query("""
            SELECT u FROM User u
            LEFT JOIN FETCH u.tenant t
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            WHERE u.id = :id AND u.tenant.id = :tenantId AND u.deletedAt IS NULL
            """)
    Optional<User> findByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.email = :email AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByEmailAndTenant_Id(@Param("email") String email, @Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.username = :username AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByUsernameAndTenant_Id(@Param("username") String username, @Param("tenantId") Long tenantId);

    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId AND u.userType = 'SUPERADMIN' AND u.deletedAt IS NULL")
    Optional<User> findSuperAdminByTenantId(@Param("tenantId") Long tenantId);

    // ── Dependency check (tenant delete) ─────────────────────────────
    @Query("SELECT COUNT(u) FROM User u WHERE u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    long countByTenantId(@Param("tenantId") Long tenantId);


    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.tenant t
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN ur.role r
            LEFT JOIN u.staff s
            WHERE u.deletedAt IS NULL
              AND u.userType = 'USER'
            ORDER BY u.createdAt DESC
            """)
    List<User> findAllGlobalUsers();

    @Query("""
SELECT DISTINCT u FROM User u
LEFT JOIN FETCH u.tenant t
LEFT JOIN FETCH u.userRoles ur
LEFT JOIN ur.role r
LEFT JOIN u.staff s
WHERE u.deletedAt IS NULL
  AND u.userType = 'SUPERADMIN'
ORDER BY u.createdAt DESC
""")
    List<User> findAllSuperAdmins();



    // company isolation data

    @Query("""
   SELECT DISTINCT u FROM User u
   LEFT JOIN FETCH u.tenant t
   LEFT JOIN FETCH u.company c
   LEFT JOIN FETCH u.userRoles ur
   LEFT JOIN ur.role r
   WHERE u.company.id = :companyId
     AND u.branch_id = :branchId
     AND u.userType NOT IN ('MASTERADMIN', 'SUPERADMIN')
     AND u.deletedAt IS NULL
   ORDER BY u.createdAt DESC
   """)
    List<User> findAllByCompanyIdAndBranchId(
            @Param("companyId") Long companyId,
            @Param("branchId")  Long branchId);


    /**
     * All non-admin users scoped to a specific company.
     * Used by COMPANY_ADMIN to list their users.
     * FIX: findAllByCompanyId() — was missing, caused compile error in TenantService
     */
    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.tenant t
            LEFT JOIN FETCH u.company c
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN ur.role r
            LEFT JOIN u.staff s
            WHERE u.company.id = :companyId
              AND u.userType NOT IN ('MASTERADMIN', 'SUPERADMIN')
              AND u.deletedAt IS NULL
            ORDER BY u.createdAt DESC
            """)
    List<User> findAllByCompanyId(@Param("companyId") Long companyId);



    /**
     * UserRepository — FINAL complete version.
     *
     * All methods needed by:
     *  - CompanyService.deleteCompany()       → countByCompanyId()
     *  - TenantService.deleteBranchSafe()     → countByBranchId()
     *  - TenantService.getUsersByCompany()    → findAllByCompanyId()
     *  - TenantService.createUser()           → existsByEmailAndCompany_Id()
     *                                           existsByUsernameAndCompany_Id()
     *  - TenantService.getUsersByCompanyAndBranch() → findAllByCompanyIdAndBranchId()
     */











        // ── Single user lookup ────────────────────────────────────────────

        @Query("""
            SELECT u FROM User u
            LEFT JOIN FETCH u.company c
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            WHERE u.id = :id AND u.company.id = :companyId AND u.deletedAt IS NULL
            """)
        Optional<User> findByIdAndCompanyId(@Param("id") Long id,
                                            @Param("companyId") Long companyId);



        // ── Company-scoped uniqueness checks ──────────────────────────────
        // FIX: these two were missing — caused compile errors in TenantService.createUser()

        @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.email = :email AND u.company.id = :companyId AND u.deletedAt IS NULL")
        boolean existsByEmailAndCompany_Id(@Param("email") String email,
                                           @Param("companyId") Long companyId);

        @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.username = :username AND u.company.id = :companyId AND u.deletedAt IS NULL")
        boolean existsByUsernameAndCompany_Id(@Param("username") String username,
                                              @Param("companyId") Long companyId);


        /**
         * Count active users under a company.
         * FIX: countByCompanyId() — was missing, caused compile error in CompanyService.deleteCompany()
         */
        @Query("SELECT COUNT(u) FROM User u WHERE u.company.id = :companyId AND u.deletedAt IS NULL")
        long countByCompanyId(@Param("companyId") Long companyId);

        /**
         * Count active users assigned to a branch.
         * FIX: countByBranchId() — was missing, caused compile error in TenantService.deleteBranchSafe()
         */
        @Query("SELECT COUNT(u) FROM User u WHERE u.branch_id = :branchId AND u.deletedAt IS NULL")
        long countByBranchId(@Param("branchId") Long branchId);


    // Add to UserRepository.java:
    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId "
            + "AND u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL OR u.status = 'ACTIVE')")
    Page<User> findAllUsersByTenantIdPaginated(
            @Param("tenantId") Long tenantId, Pageable pageable);

    @Query("SELECT u FROM User u WHERE u.company.id = :companyId "
            + "AND u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL OR u.status = 'ACTIVE')")
    Page<User> findAllByCompanyIdPaginated(
            @Param("companyId") Long companyId, Pageable pageable);

    @Query("SELECT u FROM User u WHERE u.company.id = :companyId "
            + "AND u.branch_id = :branchId "
            + "AND u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL OR u.status = 'ACTIVE')")
    Page<User> findAllByCompanyIdAndBranchIdPaginated(
            @Param("companyId") Long companyId,
            @Param("branchId")  Long branchId,
            Pageable pageable);



    // ── ADD TO UserRepository.java ────────────────────────────────────────

    // Search globally (MASTERADMIN)
    @Query("SELECT u FROM User u WHERE u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL) "
            + "AND (LOWER(u.fullName) LIKE :kw OR LOWER(u.email) LIKE :kw "
            +      "OR LOWER(u.username) LIKE :kw) "
            + "AND (:status IS NULL OR u.status = :status)")
    Page<User> searchGlobal(
            @Param("kw")     String kw,
            @Param("status") String status,
            Pageable pageable);

    // Search within a tenant
    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId "
            + "AND u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL) "
            + "AND (LOWER(u.fullName) LIKE :kw OR LOWER(u.email) LIKE :kw "
            +      "OR LOWER(u.username) LIKE :kw) "
            + "AND (:status IS NULL OR u.status = :status)")
    Page<User> searchByTenant(
            @Param("kw")       String kw,
            @Param("tenantId") Long   tenantId,
            @Param("status")   String status,
            Pageable pageable);

    // Search within a company
    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId "
            + "AND u.company.id = :companyId "
            + "AND u.userType NOT IN ('MASTERADMIN','SUPERADMIN') "
            + "AND (u.deletedAt IS NULL) "
            + "AND (LOWER(u.fullName) LIKE :kw OR LOWER(u.email) LIKE :kw "
            +      "OR LOWER(u.username) LIKE :kw) "
            + "AND (:status IS NULL OR u.status = :status)")
    Page<User> searchByCompany(
            @Param("kw")        String kw,
            @Param("tenantId")  Long   tenantId,
            @Param("companyId") Long   companyId,
            @Param("status")    String status,
            Pageable pageable);

}

























/*
package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    // ── Basic lookups (existing — unchanged) ────────────────────────────────
    Optional<User> findByEmail(String email);
    Optional<User> findByUsername(String username);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);

    // ── Login queries — loads roles + permissions eagerly ───────────────────
    */
/*@Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN FETCH r.rolePermissions rp
        LEFT JOIN FETCH rp.permission
        WHERE u.email = :email
          AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
          AND u.deletedAt IS NULL
        """)
    Optional<User> findByEmailWithRolesAndPermissions(
            @Param("email") String email,
            @Param("clientCode") String clientCode);*//*


    @Query("""
    SELECT DISTINCT u FROM User u
    LEFT JOIN FETCH u.userRoles ur
    LEFT JOIN FETCH ur.role r
    LEFT JOIN FETCH r.rolePermissions rp
    LEFT JOIN FETCH rp.permission
    LEFT JOIN u.staff s
    WHERE u.email = :email
      AND (
            u.isSuperAdmin = true
            OR :clientCode IS NULL
            OR s.clientCode = :clientCode
          )
      AND u.deletedAt IS NULL
    """)
    Optional<User> findByEmailWithRolesAndPermissions(
            @Param("email") String email,
            @Param("clientCode") String clientCode);

    */
/*@Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN FETCH r.rolePermissions rp
        LEFT JOIN FETCH rp.permission
        WHERE u.username = :username
          AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
          AND u.deletedAt IS NULL
        """)
    Optional<User> findByUsernameWithRolesAndPermissions(
            @Param("username") String username,
            @Param("clientCode") String clientCode);*//*


    @Query("""
    SELECT DISTINCT u FROM User u
    LEFT JOIN FETCH u.userRoles ur
    LEFT JOIN FETCH ur.role r
    LEFT JOIN FETCH r.rolePermissions rp
    LEFT JOIN FETCH rp.permission
    LEFT JOIN u.staff s
    WHERE u.username = :username
      AND (
            u.isSuperAdmin = true
            OR :clientCode IS NULL
            OR s.clientCode = :clientCode
          )
      AND u.deletedAt IS NULL
    """)
    Optional<User> findByUsernameWithRolesAndPermissions(
            @Param("username") String username,
            @Param("clientCode") String clientCode);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles ur LEFT JOIN FETCH ur.role WHERE u.username = :username")
    Optional<User> findByUsernameWithRoles(@Param("username") String username);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles WHERE u.id = :id")
    Optional<User> findByIdWithRoles(@Param("id") Long id);

    // ── Tenant-scoped queries (NEW — for User Management) ───────────────────
    */
/**
     * PRIMARY isolation query used by User Management screen.
     * Filters by BOTH tenantId AND staff.clientCode.
     * Apollo user (tenantId=2, clientCode="2001") never sees Athulya data.
     *//*

    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.tenant t
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN u.staff s
        WHERE u.tenant.id = :tenantId
          AND (:clientCode IS NULL OR s.clientCode = :clientCode)
          AND u.deletedAt IS NULL
        ORDER BY u.createdAt DESC
        """)
    List<User> findAllByTenantIdAndClientCode(
            @Param("tenantId") Long tenantId,
            @Param("clientCode") String clientCode);

    */
/**
     * Used for single-user fetch in Edit / Delete.
     * Prevents cross-tenant access even if userId is guessed.
     *//*

    @Query("""
        SELECT u FROM User u
        LEFT JOIN FETCH u.tenant t
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        WHERE u.id = :id AND u.tenant.id = :tenantId AND u.deletedAt IS NULL
        """)
    Optional<User> findByIdAndTenantId(
            @Param("id") Long id,
            @Param("tenantId") Long tenantId);

    // ── Uniqueness checks within tenant ─────────────────────────────────────
    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.email = :email AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByEmailAndTenant_Id(@Param("email") String email, @Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.username = :username AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByUsernameAndTenant_Id(@Param("username") String username, @Param("tenantId") Long tenantId);
}
*/






























































/*
//

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.tamsen.rfidreport.model.User;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {


    Optional<User> findByEmail(String email);
    Optional<User> findByUsername(String username);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);

    // ── Tenant-scoped queries (REQUIRED by TenantService) ──

    // FIX: use tenant.id (JPA path) not tenantId (column)
    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    List<User> findAllByTenantId(@Param("tenantId") Long tenantId);

    @Query("SELECT u FROM User u WHERE u.id = :userId AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    Optional<User> findByIdAndTenantId(@Param("userId") Long userId, @Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.email = :email AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByEmailAndTenant_Id(@Param("email") String email, @Param("tenantId") Long tenantId);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE u.username = :username AND u.tenant.id = :tenantId AND u.deletedAt IS NULL")
    boolean existsByUsernameAndTenant_Id(@Param("username") String username, @Param("tenantId") Long tenantId);

    // ── With roles and permissions (for login) ──
    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN FETCH r.rolePermissions rp
        LEFT JOIN FETCH rp.permission
        WHERE u.email = :email
        AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
        AND u.deletedAt IS NULL
        """)
    Optional<User> findByEmailWithRolesAndPermissions(
            @Param("email") String email,
            @Param("clientCode") String clientCode
    );

    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles ur
        LEFT JOIN FETCH ur.role r
        LEFT JOIN FETCH r.rolePermissions rp
        LEFT JOIN FETCH rp.permission
        WHERE u.username = :username
        AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
        AND u.deletedAt IS NULL
        """)
    Optional<User> findByUsernameWithRolesAndPermissions(
            @Param("username") String username,
            @Param("clientCode") String clientCode
    );

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles ur LEFT JOIN FETCH ur.role WHERE u.username = :username")
    Optional<User> findByUsernameWithRoles(@Param("username") String username);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userRoles WHERE u.id = :id")
    Optional<User> findByIdWithRoles(@Param("id") Long id);
}

*/

//===============================================================================

    /*
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

*//*

    @Query("SELECT u FROM User u JOIN FETCH u.roles WHERE u.username = :username")
    User findByUsernameWithRoles(String username);
*//*


    @Query("""
            SELECT DISTINCT u
            FROM User u
            LEFT JOIN FETCH u.userRoles ur
            LEFT JOIN FETCH ur.role r
            LEFT JOIN FETCH r.rolePermissions rp
            WHERE u.email = :email
            """)
    Optional<User> findByEmailWithRoles(@Param("email") String email);


    @Query("""
              SELECT DISTINCT u
              FROM User u
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              LEFT JOIN FETCH r.rolePermissions rp
              WHERE u.username = :username
            """)
    Optional<User> findByUsernameWithRoles(@Param("username") String username);

    @Query("""
              SELECT DISTINCT u
              FROM User u
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              LEFT JOIN FETCH r.rolePermissions rp
              WHERE u.id = :id
            """)
    Optional<User> findByIdWithRoles(@Param("id") Long id);

    // inside UserRepository interface
    @Query("""
              SELECT DISTINCT u
              FROM User u
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              LEFT JOIN FETCH r.rolePermissions rp
              LEFT JOIN FETCH rp.permission p
              WHERE u.username = :username
                AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
            """)
    Optional<User> findByUsernameWithRolesAndPermissions(@Param("username") String username,
                                                         @Param("clientCode") String clientCode);


    // inside UserRepository interface

    @Query("""
              SELECT DISTINCT u
              FROM User u
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              LEFT JOIN FETCH r.rolePermissions rp
              LEFT JOIN FETCH rp.permission p
              WHERE u.email = :email
                AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
            """)
    Optional<User> findByEmailWithRolesAndPermissions(@Param("email") String email,
                                                      @Param("clientCode") String clientCode);


    // ── NEW: Tenant-scoped queries (multi-tenancy) ────────────────────────────

    *//**
     * List all non-deleted users belonging to a specific tenant.
     * This is the PRIMARY query used by the User Management screen.
     * <p>
     * SQL equivalent: SELECT * FROM users WHERE tenant_id = ? AND deleted_at IS NULL
     *//*
    @Query("""
              SELECT DISTINCT u FROM User u
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              LEFT JOIN FETCH u.tenant t
              WHERE u.tenant.id = :tenantId
                AND u.deletedAt IS NULL
              ORDER BY u.createdAt DESC
            """)
    List<User> findAllByTenantId(@Param("tenantId") Long tenantId);

    *//**
     * Find user by id, enforcing tenant ownership (prevents cross-tenant access).
     * Always use this instead of findById when tenant context is available.
     *//*
    @Query("""
              SELECT u FROM User u
              LEFT JOIN FETCH u.tenant t
              LEFT JOIN FETCH u.userRoles ur
              LEFT JOIN FETCH ur.role r
              WHERE u.id = :id
                AND u.tenant.id = :tenantId
                AND u.deletedAt IS NULL
            """)
    Optional<User> findByIdAndTenantId(@Param("id") Long id,
                                       @Param("tenantId") Long tenantId);

    *//**
     * Check duplicate email within a tenant only.
     *//*
    boolean existsByEmailAndTenant_Id(String email, Long tenantId);

    *//**
     * Check duplicate username within a tenant only.
     *//*
    boolean existsByUsernameAndTenant_Id(String username, Long tenantId);

    *//**
     * Count active users per tenant (dashboard metric).
     *//*
    @Query("SELECT COUNT(u) FROM User u WHERE u.tenant.id = :tenantId AND u.status = 'ACTIVE' AND u.deletedAt IS NULL")
    long countActiveByTenantId(@Param("tenantId") Long tenantId);
}
*/






























































/*
    @Query("""
  SELECT DISTINCT u
  FROM User u
  LEFT JOIN FETCH u.userRoles ur
  LEFT JOIN FETCH ur.role r
  LEFT JOIN FETCH r.rolePermissions rp
  LEFT JOIN FETCH rp.permission p
  WHERE u.username = :username
    AND (:clientCode IS NULL OR u.staff.clientCode = :clientCode)
""")
    Optional<User> findByUsernameWithRolesAndPermissions(@Param("username") String username,
                                                         @Param("clientCode") String clientCode);*/






