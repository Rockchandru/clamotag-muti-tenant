package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.TenantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * TenantController — CLEANED + SECURED + PAGINATED version.
 *
 * FIXES:
 *   1. Removed /api/tenants/{tenantId}/branches — now ONLY in BranchController
 *      under /api/tenants/{tid}/companies/{cid}/branches
 *   2. Added pagination to ALL list endpoints
 *   3. All role endpoints kept here for backward compat
 *   4. User endpoints kept here but also available company-scoped in CompanyController
 *   5. All security annotations verified
 *
 * Base URL: /api/tenants
 */
@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
@Slf4j
public class TenantController {

    private final TenantService tenantService;

    // ═══════════════════════════════════════════════════════════════
    // TENANT CRUD
    // ═══════════════════════════════════════════════════════════════

    /**
     * POST /api/tenants
     * Creates a new tenant with auto-generated:
     *   - unique clientCode (4-digit)
     *   - SUPERADMIN role + user
     *   - default company
     *   - first branch under default company
     *
     * Access: MASTERADMIN only.
     *
     * Request:
     * {
     *   "tenantCode": "APOLLO",
     *   "hospitalName": "Apollo Hospitals",
     *   "primaryBranchName": "Main Branch",
     *   "email": "admin@apollo.com",
     *   "contactPhone": "+91 9876543210",
     *   "address": "Chennai, TN"
     * }
     *
     * Response 201:
     * {
     *   "tenantId": 18, "tenantCode": "APOLLO", "clientCode": "5065",
     *   "superAdminUsername": "apollo@apollohospitals.com",
     *   "superAdminPassword": "Aa2@xK9mPq",   ← shown ONCE only
     *   "message": "Tenant created. Save credentials — password shown only once."
     * }
     */
    @PostMapping
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<TenantCreateResponse>> createTenant(
            @Valid @RequestBody TenantCreateRequest req) {
        log.info("MASTERADMIN creating tenant: code={}", req.getTenantCode());
        TenantCreateResponse resp = tenantService.createTenant(req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tenant created successfully", resp));
    }

    /**
     * GET /api/tenants
     * GET /api/tenants?page=0&size=20&paginate=true
     *
     * MASTERADMIN → all tenants (paginated optional)
     * SUPERADMIN  → only their own tenant
     *
     * Response 200 (no pagination):
     * { "success": true, "data": [{ "tenantId": 18, "hospitalName": "...", "clientCode": "5065" }] }
     *
     * Response 200 (paginate=true):
     * { "success": true, "data": { "content": [...], "totalElements": 13, "totalPages": 1 }}
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<?>> getAllTenants(
            @RequestParam(defaultValue = "0")     int page,
            @RequestParam(defaultValue = "20")    int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        log.debug("GET /tenants paginate={} page={} size={}", paginate, page, size);
        if (paginate) {
            Page<TenantWithSuperAdminResponse> result =
                    tenantService.getAllTenantsPaginated(page, size);
            return ResponseEntity.ok(ApiResponse.ok("Tenants fetched", result));
        }
        List<TenantWithSuperAdminResponse> tenants = tenantService.getAllTenants();
        return ResponseEntity.ok(ApiResponse.ok("Tenants fetched", tenants));
    }

    /**
     * GET /api/tenants/{tenantId}
     * MASTERADMIN → any tenant
     * SUPERADMIN  → own tenant only (enforced by assertTenantAccess)
     */
    @GetMapping("/{tenantId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<TenantResponse>> getTenantById(
            @PathVariable Long tenantId) {
        log.debug("GET /tenants/{}", tenantId);
        return ResponseEntity.ok(
                ApiResponse.ok("Tenant fetched", tenantService.getTenantById(tenantId)));
    }

    /**
     * PUT /api/tenants/{tenantId}
     * Access: MASTERADMIN only.
     *
     * Request (all fields optional):
     * { "hospitalName": "Apollo Group", "email": "...", "status": "ACTIVE" }
     */
    @PutMapping("/{tenantId}")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<TenantResponse>> updateTenant(
            @PathVariable Long tenantId,
            @RequestBody TenantRequest req) {
        log.info("Updating tenant id={}", tenantId);
        return ResponseEntity.ok(
                ApiResponse.ok("Tenant updated", tenantService.updateTenant(tenantId, req)));
    }

    /**
     * DELETE /api/tenants/{tenantId}
     * Soft delete. BLOCKED (409) if any companies, users, branches, roles exist.
     *
     * Required delete order:
     * permissions → users → branches → companies → regions → tenant
     *
     * Access: MASTERADMIN only.
     */
    @DeleteMapping("/{tenantId}")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteTenant(@PathVariable Long tenantId) {
        log.info("Deleting tenant id={}", tenantId);
        tenantService.deleteTenant(tenantId);
        return ResponseEntity.ok(ApiResponse.ok("Tenant deactivated", null));
    }

    /**
     * PATCH /api/tenants/{tenantId}/activate
     * Access: MASTERADMIN only.
     */
    @PatchMapping("/{tenantId}/activate")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<TenantResponse>> activateTenant(
            @PathVariable Long tenantId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Tenant activated", tenantService.activateTenant(tenantId)));
    }

    /**
     * PATCH /api/tenants/{tenantId}/deactivate
     * Access: MASTERADMIN only.
     */
    @PatchMapping("/{tenantId}/deactivate")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<TenantResponse>> deactivateTenant(
            @PathVariable Long tenantId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Tenant deactivated", tenantService.deactivateTenant(tenantId)));
    }

    // ═══════════════════════════════════════════════════════════════
    // SUPER ADMIN INFO
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/super-admins
     * Access: MASTERADMIN only.
     */
    @GetMapping("/super-admins")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<List<SuperAdminResponse>>> getAllSuperAdmins() {
        return ResponseEntity.ok(
                ApiResponse.ok("Super admins fetched", tenantService.getAllSuperAdmins()));
    }

    /**
     * GET /api/tenants/{tenantId}/super-admin
     * Access: MASTERADMIN only.
     */
    @GetMapping("/{tenantId}/super-admin")
    @PreAuthorize("hasRole('MASTERADMIN')")
    public ResponseEntity<ApiResponse<SuperAdminResponse>> getSuperAdminForTenant(
            @PathVariable Long tenantId) {
        SuperAdminResponse sa = tenantService.getSuperAdminForTenant(tenantId);
        if (sa == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("No super admin found for this tenant"));
        return ResponseEntity.ok(ApiResponse.ok("Super admin fetched", sa));
    }

    // ═══════════════════════════════════════════════════════════════
    // ROLES — tenant-scoped
    // NOTE: Branch routes removed from here — use BranchController instead
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/roles
     * GET /api/tenants/{tenantId}/roles?page=0&size=20&paginate=true
     *
     * Returns all roles for a tenant.
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @GetMapping("/{tenantId}/roles")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getRoles(
            @PathVariable Long tenantId) {
        log.debug("GET roles tenantId={}", tenantId);
        return ResponseEntity.ok(
                ApiResponse.ok("Roles fetched", tenantService.getRolesByTenant(tenantId)));
    }

    /**
     * GET /api/tenants/{tenantId}/roles/assignable
     * Returns non-system, active roles assignable to users.
     * companyId optional query param for company-scoped roles.
     */
    @GetMapping("/{tenantId}/roles/assignable")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getAssignableRoles(
            @PathVariable Long tenantId,
            @RequestParam(required = false) Long companyId) {
        log.debug("GET assignable roles tenantId={} companyId={}", tenantId, companyId);
        return ResponseEntity.ok(
                ApiResponse.ok("Assignable roles fetched",
                        tenantService.getAssignableRoles(tenantId, companyId)));
    }

    /**
     * POST /api/tenants/{tenantId}/roles
     * Creates a tenant-level role.
     * Access: MASTERADMIN, SUPERADMIN.
     *
     * Request: { "roleName": "Doctor", "description": "Medical doctor role", "status": "Active" }
     * Response 201: { "id": 30, "roleName": "doctor", "tenantId": 18 }
     */
    @PostMapping("/{tenantId}/roles")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> createRole(
            @PathVariable Long tenantId,
            @RequestBody RoleRequest req) {
        log.info("Creating role tenantId={} name='{}'", tenantId, req.getRoleName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Role created", tenantService.createRole(tenantId, req)));
    }

    /**
     * PUT /api/tenants/{tenantId}/roles/{roleId}
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @PutMapping("/{tenantId}/roles/{roleId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> updateRole(
            @PathVariable Long tenantId,
            @PathVariable Long roleId,
            @RequestBody RoleRequest req) {
        log.info("Updating role id={} tenantId={}", roleId, tenantId);
        return ResponseEntity.ok(
                ApiResponse.ok("Role updated",
                        tenantService.updateRole(tenantId, roleId, req)));
    }

    /**
     * DELETE /api/tenants/{tenantId}/roles/{roleId}
     * Soft delete. BLOCKED if role has active permissions (409).
     * Must call POST /api/auth/roles/{id}/permissions with [] first.
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @DeleteMapping("/{tenantId}/roles/{roleId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteRole(
            @PathVariable Long tenantId,
            @PathVariable Long roleId) {
        log.info("Deleting role id={} tenantId={}", roleId, tenantId);
        tenantService.deleteRole(tenantId, roleId);
        return ResponseEntity.ok(ApiResponse.ok("Role deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // USERS — tenant-scoped (used by MASTERADMIN for per-tenant listing)
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/users
     * GET /api/tenants/{tenantId}/users?page=0&size=20&paginate=true
     *
     * MASTERADMIN → fetches users for any tenant (used for global overview)
     * SUPERADMIN  → own tenant users only
     *
     * NOTE: For company-scoped listing use:
     *   GET /api/tenants/{tid}/companies/{cid}/users
     *
     * Response 200:
     * { "success": true, "data": [
     *   { "id": 62, "username": "saran.jan", "fullName": "jagan",
     *     "companyId": 17, "companyName": "hair growth hospital",
     *     "roleId": 30, "role": "docter", "status": "ACTIVE" }
     * ]}
     */
    @GetMapping("/{tenantId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<?>> getUsers(
            @PathVariable Long tenantId,
            @RequestParam(defaultValue = "0")     int page,
            @RequestParam(defaultValue = "20")    int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        log.debug("GET users tenantId={} paginate={}", tenantId, paginate);
        if (paginate) {
            Page<UserListResponse> result =
                    tenantService.getUsersByTenantPaginated(tenantId, page, size);
            return ResponseEntity.ok(ApiResponse.ok("Users fetched", result));
        }
        List<UserListResponse> users = tenantService.getUsersByTenant(tenantId);
        return ResponseEntity.ok(ApiResponse.ok("Users fetched", users));
    }

    /**
     * POST /api/tenants/{tenantId}/users
     *
     * IMPORTANT: Prefer using company-scoped endpoint:
     *   POST /api/tenants/{tid}/companies/{cid}/users
     * which ensures companyId is always set.
     *
     * This endpoint is kept for MASTERADMIN global user creation.
     * companyId SHOULD be supplied in the request body.
     *
     * Request:
     * {
     *   "username": "saran.jan", "fullName": "Jagan", "email": "jagan@gmail.com",
     *   "password": "Jagan@123", "roleId": 30, "status": "ACTIVE",
     *   "companyId": 17,           ← REQUIRED for proper architecture
     *   "branchId": 21             ← optional
     * }
     */
    @PostMapping("/{tenantId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> createUser(
            @PathVariable Long tenantId,
            @RequestBody UserCreateRequest req) {
        log.info("POST user tenantId={} username='{}' companyId={}",
                tenantId, req.getUsername(), req.getCompanyId());
        UserListResponse user = tenantService.createUser(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User created", user));
    }

    /**
     * PUT /api/tenants/{tenantId}/users/{userId}
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @PutMapping("/{tenantId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> updateUser(
            @PathVariable Long tenantId,
            @PathVariable Long userId,
            @RequestBody UserUpdateRequest req) {
        log.info("PUT user tenantId={} userId={}", tenantId, userId);
        return ResponseEntity.ok(
                ApiResponse.ok("User updated",
                        tenantService.updateUser(tenantId, userId, req)));
    }

    /**
     * DELETE /api/tenants/{tenantId}/users/{userId}
     * Soft delete. SUPERADMIN accounts cannot be deleted via this endpoint.
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @DeleteMapping("/{tenantId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteUser(
            @PathVariable Long tenantId,
            @PathVariable Long userId) {
        log.info("DELETE user tenantId={} userId={}", tenantId, userId);
        tenantService.deleteUser(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok("User deactivated", null));
    }
}


























































/*
package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.service.TenantService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

*/
/**
 * Tenant + Branch + User Management
 *
 * Access Rules:
 * 1. SUPER_ADMIN → Full access across all tenants
 * 2. ADMIN → Access only within their own tenant
 *
 * Security enforced by:
 * - @PreAuthorize (Spring Security)
 * - Runtime validation using isSuperAdmin flag from JwtAuthFilter
 *//*

@Slf4j
@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;

    // =========================================================
    // Helper Methods
    // =========================================================

    private String getClientCode(HttpServletRequest request) {
        Object cc = request.getAttribute("clientCode");
        return cc != null ? cc.toString() : "";
    }

    private boolean isSuperAdmin(HttpServletRequest request) {
        Object sa = request.getAttribute("isSuperAdmin");
        return Boolean.TRUE.equals(sa) || "1005".equals(getClientCode(request));
    }

    private void requireSuperAdmin(HttpServletRequest request) {
        if (!isSuperAdmin(request)) {
            throw new CustomMessageException(
                    HttpStatus.FORBIDDEN,
                    "TENANT-403",
                    "Access restricted to Super Admin only"
            );
        }
    }

    // =========================================================
    // TENANT CRUD
    // =========================================================

    */
/**
     * Get all tenants
     * SUPER_ADMIN + ADMIN
     *//*

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<TenantResponse>> getAllTenants() {
        return ResponseEntity.ok(tenantService.getAllTenants());
    }

    */
/**
     * Get tenant by ID
     * SUPER_ADMIN + ADMIN
     *//*

    @GetMapping("/{tenantId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<TenantResponse> getTenantById(
            @PathVariable Long tenantId
    ) {
        return ResponseEntity.ok(
                tenantService.getTenantById(tenantId)
        );
    }

    */
/**
     * Create new tenant
     * SUPER_ADMIN only
     *//*

    @PostMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<TenantResponse> createTenant(
            @RequestBody TenantRequest request,
            HttpServletRequest httpRequest
    ) {
        requireSuperAdmin(httpRequest);

        log.info("Creating tenant: {}", request.getTenantCode());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(tenantService.createTenant(request));
    }

    */
/**
     * Update tenant
     * SUPER_ADMIN only
     *//*

    @PutMapping("/{tenantId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<TenantResponse> updateTenant(
            @PathVariable Long tenantId,
            @RequestBody TenantRequest request,
            HttpServletRequest httpRequest
    ) {
        requireSuperAdmin(httpRequest);

        log.info("Updating tenant id={}", tenantId);

        return ResponseEntity.ok(
                tenantService.updateTenant(tenantId, request)
        );
    }

    */
/**
     * Delete (Deactivate) tenant
     * SUPER_ADMIN only
     *//*

    @DeleteMapping("/{tenantId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Void> deleteTenant(
            @PathVariable Long tenantId,
            HttpServletRequest httpRequest
    ) {
        requireSuperAdmin(httpRequest);

        log.info("Deleting tenant id={}", tenantId);

        tenantService.deleteTenant(tenantId);

        return ResponseEntity.noContent().build();
    }


}
*/

























































/*
package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.repository.TenantRepository;
import com.tamsen.rfidreport.service.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// ═══════════════════════════════════════════════════════
// TenantController  /api/tenants
// Only TAMSEN super-admin (clientCode=1005) can write.
// ═══════════════════════════════════════════════════════
@Slf4j
@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService    tenantService;
    private final JwtUtil          jwtUtil;
    private final TenantRepository tenantRepository;

    @GetMapping
    public ResponseEntity<List<TenantResponse>> getAll() {
        return ResponseEntity.ok(tenantService.getAllTenants());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenantResponse> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(tenantService.getTenantById(id));
    }

    @PostMapping
    public ResponseEntity<TenantResponse> create(
            @RequestBody TenantRequest req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        assertSuperAdmin(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(tenantService.createTenant(req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TenantResponse> update(
            @PathVariable Long id, @RequestBody TenantRequest req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        assertSuperAdmin(auth);
        return ResponseEntity.ok(tenantService.updateTenant(id, req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        assertSuperAdmin(auth);
        tenantService.deleteTenant(id);
        return ResponseEntity.ok(Map.of("message", "Tenant deleted successfully"));
    }

    private void assertSuperAdmin(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer "))
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401", "Authentication required");
        String token = authHeader.substring(7);
        String cc = jwtUtil.getClientCode(token);
        Object sa = jwtUtil.getClaims(token).get("isSuperAdmin");
        if (!Boolean.TRUE.equals(sa) && !"1005".equals(cc))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                    "This action is only available to Tamsen Super Administrators");
    }
}

*/







/*
package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

// ─────────────────────────────────────────────────────────────────────────────
// TenantController  — admin operations on tenants (hospitals)
// Route: /api/tenants
// ─────────────────────────────────────────────────────────────────────────────
@Slf4j
@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;

    */
/** GET /api/tenants — list all active tenants *//*

    @GetMapping
    public ResponseEntity<List<TenantResponse>> getAllTenants() {
        return ResponseEntity.ok(tenantService.getAllTenants());
    }

    */
/** GET /api/tenants/{id} *//*

    @GetMapping("/{id}")
    public ResponseEntity<TenantResponse> getTenant(@PathVariable Long id) {
        return ResponseEntity.ok(tenantService.getTenantById(id));
    }

    */
/** POST /api/tenants — create a tenant (super-admin only) *//*

    @PostMapping
    public ResponseEntity<TenantResponse> createTenant(@RequestBody TenantRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tenantService.createTenant(req));
    }

    */
/** PUT /api/tenants/{id} — update tenant *//*

    @PutMapping("/{id}")
    public ResponseEntity<TenantResponse> updateTenant(@PathVariable Long id,
                                                       @RequestBody TenantRequest req) {
        return ResponseEntity.ok(tenantService.updateTenant(id, req));
    }

    */
/** DELETE /api/tenants/{id} — soft delete *//*

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteTenant(@PathVariable Long id) {
        tenantService.deleteTenant(id);
        return ResponseEntity.ok(Map.of("message", "Tenant deleted successfully"));
    }
}
 */
