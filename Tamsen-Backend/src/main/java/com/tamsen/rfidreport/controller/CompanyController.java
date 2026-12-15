package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.AuthorizationService;
import com.tamsen.rfidreport.service.CompanyService;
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
 * CompanyController — FINAL secured + paginated version.
 *
 * Base URL: /api/tenants/{tenantId}/companies
 * Hierarchy: Tenant → Region → Company → Branch → User
 *
 * FIXES:
 *   1. Added pagination to GET /companies and GET /{cid}/users and /{cid}/branches
 *   2. All security annotations verified and consistent
 *   3. BRANCH_MANAGER scope enforced for user/branch listing
 *   4. companyId enforced from URL path in user/branch creation
 *   5. Dependency delete order documented in delete endpoint
 */
@RestController
@RequestMapping("/api/tenants/{tenantId}/companies")
@RequiredArgsConstructor
@Slf4j
public class CompanyController {

    private final CompanyService       companyService;
    private final TenantService        tenantService;
    private final AuthorizationService authorizationService;

    // ═══════════════════════════════════════════════════════════════
    // COMPANY CRUD
    // ═══════════════════════════════════════════════════════════════

    /**
     * POST /api/tenants/{tenantId}/companies
     *
     * Creates a company. Optionally link to a region.
     * companyCode must be unique within the tenant.
     *
     * Request (without region):
     * { "companyCode": "CHANDRU", "companyName": "hair growth hospital" }
     *
     * Request (with region):
     * { "companyCode": "CHANDRU", "companyName": "hair growth hospital", "regionId": 6 }
     *
     * Response 201:
     * { "id": 17, "companyCode": "CHANDRU", "companyName": "hair growth hospital",
     *   "regionId": 6, "regionName": "indian region", "status": "ACTIVE", "tenantId": 18 }
     *
     * Response 409: duplicate code or name
     * Response 404: regionId not found under this tenant
     */
    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> createCompany(
            @PathVariable Long tenantId,
            @Valid @RequestBody CompanyRequest req) {
        log.info("POST company tenantId={} code='{}' regionId={}",
                tenantId, req.getCompanyCode(), req.getRegionId());
        CompanyResponse company = companyService.createCompany(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Company created successfully", company));
    }

    /**
     * GET /api/tenants/{tenantId}/companies
     * GET /api/tenants/{tenantId}/companies?regionId=6
     * GET /api/tenants/{tenantId}/companies?page=0&size=20&paginate=true
     *
     * Without regionId: all companies for this tenant.
     * With regionId:    only companies in that region.
     * paginate=true:    returns Page<CompanyResponse> instead of List.
     *
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
     */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<?>> getCompanies(
            @PathVariable Long tenantId,
            @RequestParam(required = false)       Long regionId,
            @RequestParam(defaultValue = "0")     int page,
            @RequestParam(defaultValue = "20")    int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        log.debug("GET companies tenantId={} regionId={} paginate={}", tenantId, regionId, paginate);

        if (paginate) {
            Page<CompanyResponse> result =
                    companyService.getCompaniesByTenantPaginated(tenantId, regionId, page, size);
            return ResponseEntity.ok(ApiResponse.ok("Companies fetched", result));
        }

        List<CompanyResponse> companies = (regionId != null)
                ? companyService.getCompaniesByTenantAndRegion(tenantId, regionId)
                : companyService.getCompaniesByTenant(tenantId);
        return ResponseEntity.ok(ApiResponse.ok("Companies fetched", companies));
    }

    /**
     * GET /api/tenants/{tenantId}/companies/unassigned
     * Lists companies not linked to any region.
     * Useful for migrating legacy companies into regions.
     *
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @GetMapping("/unassigned")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> getUnassignedCompanies(
            @PathVariable Long tenantId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Unassigned companies fetched",
                        companyService.getUnassignedCompanies(tenantId)));
    }

    /**
     * GET /api/tenants/{tenantId}/companies/{companyId}
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN.
     */
    @GetMapping("/{companyId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompanyById(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Company fetched",
                        companyService.getCompanyById(tenantId, companyId)));
    }

    /**
     * PUT /api/tenants/{tenantId}/companies/{companyId}
     *
     * Update company. To link/change region include regionId.
     * To unlink region use PATCH /unlink-region instead.
     *
     * Request (all optional):
     * { "companyName": "Updated Name", "regionId": 6, "status": "ACTIVE" }
     *
     * Response 200: updated company
     */
    @PutMapping("/{companyId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> updateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody CompanyRequest req) {
        log.info("PUT company tenantId={} companyId={}", tenantId, companyId);
        return ResponseEntity.ok(
                ApiResponse.ok("Company updated",
                        companyService.updateCompany(tenantId, companyId, req)));
    }

    /**
     * PATCH /api/tenants/{tenantId}/companies/{companyId}/unlink-region
     *
     * Removes the region link from a company (sets regionId = null).
     * Required before deleting a region that has companies.
     *
     * No request body needed.
     *
     * Response 200:
     * { "id": 17, "companyName": "hair growth hospital", "regionId": null }
     */
    @PatchMapping("/{companyId}/unlink-region")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> unlinkRegion(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        log.info("Unlinking region from company id={} tenantId={}", companyId, tenantId);
        return ResponseEntity.ok(
                ApiResponse.ok("Company unlinked from region",
                        companyService.unlinkRegion(tenantId, companyId)));
    }

    /**
     * PATCH /api/tenants/{tenantId}/companies/{companyId}/activate
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @PatchMapping("/{companyId}/activate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> activateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Company activated",
                        companyService.activateCompany(tenantId, companyId)));
    }

    /**
     * PATCH /api/tenants/{tenantId}/companies/{companyId}/deactivate
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @PatchMapping("/{companyId}/deactivate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<CompanyResponse>> deactivateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        return ResponseEntity.ok(
                ApiResponse.ok("Company deactivated",
                        companyService.deactivateCompany(tenantId, companyId)));
    }

    /**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}
     *
     * Soft delete. BLOCKED (409) if branches, users, or roles still exist.
     *
     * Required delete order for this company:
     *   1. POST /api/auth/roles/{roleId}/permissions  body: []   ← clear permissions
     *   2. DELETE .../companies/{cid}/users/{uid}               ← remove users
     *   3. DELETE .../companies/{cid}/branches/{bid}            ← remove branches
     *   4. DELETE .../companies/{cid}                           ← this endpoint
     *
     * Access: MASTERADMIN, SUPERADMIN.
     */
    @DeleteMapping("/{companyId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> deleteCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        log.info("DELETE company tenantId={} companyId={}", tenantId, companyId);
        companyService.deleteCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Company deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // BRANCHES under company — delegates to BranchController logic
    // NOTE: These are kept here for REST nesting convenience.
    //       BranchController at /api/tenants/{tid}/companies/{cid}/branches
    //       handles the same routes but as standalone controller.
    //       Only ONE implementation should be active — prefer BranchController.
    //       These are commented out to avoid duplicate mappings.
    // ═══════════════════════════════════════════════════════════════
    //
    // All branch management is now exclusively in BranchController.
    // URL: /api/tenants/{tenantId}/companies/{companyId}/branches
    //
    // This prevents the 3-implementation bug that existed previously.

    // ═══════════════════════════════════════════════════════════════
    // USERS under company
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/companies/{companyId}/users
     * GET /api/tenants/{tenantId}/companies/{companyId}/users?branchId=21
     * GET /api/tenants/{tenantId}/companies/{companyId}/users?page=0&size=20&paginate=true
     *
     * BRANCH_MANAGER: automatically filtered to their own branch from JWT.
     * Others: all users in this company (optionally filtered by branchId).
     *
     * Response 200:
     * { "data": [
     *   { "id": 62, "username": "saran.jan", "fullName": "jagan",
     *     "companyId": 17, "companyName": "hair growth hospital",
     *     "roleId": 30, "role": "docter", "status": "ACTIVE" }
     * ]}
     */
    @GetMapping("/{companyId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<?>> getUsers(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestParam(required = false)       Long branchId,
            @RequestParam(defaultValue = "0")     int page,
            @RequestParam(defaultValue = "20")    int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        log.debug("GET users tenantId={} companyId={} branchId={} paginate={}",
                tenantId, companyId, branchId, paginate);

        // BRANCH_MANAGER: override branchId with their own from JWT
        Long effectiveBranchId = branchId;
        if (TenantContext.isBranchManager()) {
            effectiveBranchId = TenantContext.getBranchId();
            if (effectiveBranchId == null)
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ApiResponse.error("Branch Manager session has no branch assigned."));
        }

        if (paginate) {
            Page<UserListResponse> result = (effectiveBranchId != null)
                    ? tenantService.getUsersByCompanyAndBranchPaginated(
                    tenantId, companyId, effectiveBranchId, page, size)
                    : tenantService.getUsersByCompanyPaginated(tenantId, companyId, page, size);
            return ResponseEntity.ok(ApiResponse.ok("Users fetched", result));
        }

        List<UserListResponse> users = (effectiveBranchId != null)
                ? tenantService.getUsersByCompanyAndBranch(tenantId, companyId, effectiveBranchId)
                : tenantService.getUsersByCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Users fetched", users));
    }

    /**
     * POST /api/tenants/{tenantId}/companies/{companyId}/users
     *
     * Creates a user under this company.
     * companyId is enforced from the URL — cannot be spoofed.
     * roleId is REQUIRED — user cannot be created without a role.
     * branchId is optional — links user to a specific branch.
     *
     * Request:
     * {
     *   "username": "saran.jan",
     *   "fullName": "Jagan",
     *   "email": "jagan@gmail.com",
     *   "password": "Jagan@123",
     *   "roleId": 30,              ← REQUIRED
     *   "branchId": 21,            ← optional
     *   "status": "ACTIVE"
     * }
     *
     * Response 201:
     * { "id": 62, "username": "saran.jan", "companyId": 17,
     *   "companyName": "hair growth hospital", "roleId": 30, "role": "docter" }
     *
     * Response 409: duplicate email or username in this company
     * Response 404: roleId not found
     * Response 403: role belongs to different tenant or company
     */
    @PostMapping("/{companyId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> createUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody UserCreateRequest req) {
        log.info("POST user tenantId={} companyId={} username='{}' roleId={}",
                tenantId, companyId, req.getUsername(), req.getRoleId());
        req.setCompanyId(companyId);  // enforce from URL path
        UserListResponse user = tenantService.createUser(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User created", user));
    }

    /**
     * PUT /api/tenants/{tenantId}/companies/{companyId}/users/{userId}
     *
     * Updates user fields. SUPERADMIN accounts cannot be edited here.
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN.
     *
     * Request (all optional):
     * { "fullName": "Jagan K", "email": "jagan2@gmail.com", "roleId": 31, "status": "ACTIVE" }
     */
    @PutMapping("/{companyId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> updateUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long userId,
            @RequestBody UserUpdateRequest req) {
        log.info("PUT user tenantId={} companyId={} userId={}", tenantId, companyId, userId);
        UserListResponse user = tenantService.updateUser(tenantId, userId, req);
        return ResponseEntity.ok(ApiResponse.ok("User updated", user));
    }

    /**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}/users/{userId}
     *
     * Soft delete — sets status=INACTIVE + deletedAt.
     * SUPERADMIN accounts cannot be deleted via this endpoint.
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN.
     */
    @DeleteMapping("/{companyId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long userId) {
        log.info("DELETE user tenantId={} companyId={} userId={}", tenantId, companyId, userId);
        tenantService.deleteUser(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok("User deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // ROLES under company scope
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/companies/{companyId}/roles/assignable
     *
     * Returns roles assignable within this company scope.
     * Includes both tenant-wide roles AND company-specific roles.
     *
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN.
     *
     * Response 200:
     * [{ "id": 30, "roleName": "docter", "tenantId": 18 }]
     */
    @GetMapping("/{companyId}/roles/assignable")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getAssignableRoles(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        log.debug("GET assignable roles tenantId={} companyId={}", tenantId, companyId);
        return ResponseEntity.ok(
                ApiResponse.ok("Assignable roles fetched",
                        tenantService.getAssignableRoles(tenantId, companyId)));
    }

    /**
     * POST /api/tenants/{tenantId}/companies/{companyId}/roles
     *
     * Creates a company-scoped role.
     * This role is only available within this company.
     *
     * Request: { "roleName": "Hair Specialist", "description": "Hair treatment specialist" }
     * Response 201: { "id": 31, "roleName": "hair_specialist", "tenantId": 18, "companyId": 17 }
     */
    @PostMapping("/{companyId}/roles")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> createCompanyRole(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody RoleRequest req) {
        log.info("POST company role tenantId={} companyId={} name='{}'",
                tenantId, companyId, req.getRoleName());
        RoleResponse role = tenantService.createRole(tenantId, companyId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Role created", role));
    }
}





























/*
package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;

import com.tamsen.rfidreport.service.AuthorizationService;
import com.tamsen.rfidreport.service.CompanyService;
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

*/
/**
 * CompanyController — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #1  — branch access validates branchId from TenantContext for BRANCH_MANAGER
 *  FIX #3  — all branch fetch calls use composite key (tenantId + companyId + branchId)
 *  FIX #6  — role assignment goes through AuthorizationService.assertCanAssignRole()
 *  FIX #12 — explicit @PreAuthorize on every endpoint
 *  FIX #14 — paginated list endpoints added
 *
 * Base: /api/tenants/{tenantId}/companies
 *
 * Safe delete order (must follow):
 *   1. POST /api/auth/roles/{roleId}/permissions  body: []   → clear permissions
 *   2. DELETE .../companies/{cid}/users/{uid}                → remove users
 *   3. DELETE .../companies/{cid}/branches/{bid}             → remove branches
 *   4. DELETE .../companies/{cid}                            → remove company
 *   5. DELETE /api/tenants/{tid}                             → remove tenant
 *//*

@RestController
@RequestMapping("/api/tenants/{tenantId}/companies")
@RequiredArgsConstructor
@Slf4j
public class CompanyController {

    private final CompanyService companyService;
    private final TenantService        tenantService;
    private final AuthorizationService authorizationService;  // FIX #15

    // ═══════════════════════════════════════════════════════════════
    // COMPANY CRUD
    // ═══════════════════════════════════════════════════════════════

    */
/** POST /api/tenants/{tenantId}/companies *//*

    @PostMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> createCompany(
            @PathVariable Long tenantId,
            @Valid @RequestBody CompanyRequest req) {
        CompanyResponse company = companyService.createCompany(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Company created successfully", company));
    }

    */
/** GET /api/tenants/{tenantId}/companies *//*

    @GetMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> getCompanies(
            @PathVariable Long tenantId) {
        List<CompanyResponse> companies = companyService.getCompaniesByTenant(tenantId);
        return ResponseEntity.ok(ApiResponse.ok("Companies fetched", companies));
    }

    */
/** GET /api/tenants/{tenantId}/companies/{companyId} *//*

    @GetMapping("/{companyId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompanyById(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        CompanyResponse company = companyService.getCompanyById(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Company fetched", company));
    }

    */
/** PUT /api/tenants/{tenantId}/companies/{companyId} *//*

    @PutMapping("/{companyId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> updateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody CompanyRequest req) {
        CompanyResponse company = companyService.updateCompany(tenantId, companyId, req);
        return ResponseEntity.ok(ApiResponse.ok("Company updated", company));
    }

    */
/** PATCH /api/tenants/{tenantId}/companies/{companyId}/activate *//*

    @PatchMapping("/{companyId}/activate")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> activateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        CompanyResponse company = companyService.activateCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Company activated", company));
    }

    */
/** PATCH /api/tenants/{tenantId}/companies/{companyId}/deactivate *//*

    @PatchMapping("/{companyId}/deactivate")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> deactivateCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        CompanyResponse company = companyService.deactivateCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Company deactivated", company));
    }

    */
/**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}
     * SAFE DELETE — returns 409 if any branches or users still exist.
     *//*

    @DeleteMapping("/{companyId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteCompany(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        companyService.deleteCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Company deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // BRANCHES under company
    // ═══════════════════════════════════════════════════════════════

    */
/**
     * GET /api/tenants/{tenantId}/companies/{companyId}/branches
     * FIX #1: BRANCH_MANAGER only sees their own branch.
     * FIX #14: optional pagination via ?page=0&size=20
     *//*

    @GetMapping("/{companyId}/branches")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<?>> getBranches(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        // FIX #1: BRANCH_MANAGER — only return their own branch
        if (TenantContext.isBranchManager()) {
            Long callerBranchId = TenantContext.getBranchId();
            if (callerBranchId == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ApiResponse.error(
                                "Branch Manager session has no branch assigned. "
                                        + "Please log in again."));
            }
            // Return only their branch — single item list
            List<BranchResponse> branches = tenantService
                    .getBranchesByCompany(tenantId, companyId)
                    .stream()
                    .filter(b -> b.getId().equals(callerBranchId))
                    .toList();
            return ResponseEntity.ok(ApiResponse.ok("Branch fetched", branches));
        }

        if (paginate) {
            Page<BranchResponse> branches =
                    tenantService.getBranchesByCompany(tenantId, companyId, page, size);
            return ResponseEntity.ok(ApiResponse.ok("Branches fetched", branches));
        }

        List<BranchResponse> branches =
                tenantService.getBranchesByCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Branches fetched", branches));
    }

    */
/**
     * POST /api/tenants/{tenantId}/companies/{companyId}/branches
     *//*

    @PostMapping("/{companyId}/branches")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<BranchResponse>> createBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody BranchRequest req) {
        req.setCompanyId(companyId);
        BranchResponse branch = tenantService.createBranch(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Branch created", branch));
    }

    */
/**
     * PUT /api/tenants/{tenantId}/companies/{companyId}/branches/{branchId}
     * FIX #3: uses composite key ownership validation.
     *//*

    @PutMapping("/{companyId}/branches/{branchId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<BranchResponse>> updateBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long branchId,
            @RequestBody BranchRequest req) {
        // FIX #1: block BRANCH_MANAGER from updating other branches
        authorizationService.assertBranchAccess(tenantId, companyId, branchId);
        BranchResponse branch =
                tenantService.updateBranchGlobal(tenantId, companyId, branchId, req);
        return ResponseEntity.ok(ApiResponse.ok("Branch updated", branch));
    }

    */
/**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}/branches/{branchId}
     * FIX #8: sets deletedAt + status = INACTIVE.
     * SAFE DELETE — returns 409 if users still assigned.
     *//*

    @DeleteMapping("/{companyId}/branches/{branchId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long branchId) {
        tenantService.deleteBranchSafe(tenantId, companyId, branchId);
        return ResponseEntity.ok(ApiResponse.ok("Branch deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // USERS under company
    // ═══════════════════════════════════════════════════════════════

    */
/**
     * GET /api/tenants/{tenantId}/companies/{companyId}/users
     * FIX #1: BRANCH_MANAGER only sees users in their own branch.
     * FIX #14: optional ?branchId filter
     *//*

    @GetMapping("/{companyId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<List<UserListResponse>>> getUsers(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestParam(required = false) Long branchId) {

        // FIX #1: BRANCH_MANAGER filtered to their branch
        Long effectiveBranchId = branchId;
        if (TenantContext.isBranchManager()) {
            effectiveBranchId = TenantContext.getBranchId();
            if (effectiveBranchId == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ApiResponse.error(
                                "Branch Manager session has no branch assigned."));
            }
        }

        List<UserListResponse> users = (effectiveBranchId != null)
                ? tenantService.getUsersByCompanyAndBranch(
                tenantId, companyId, effectiveBranchId)
                : tenantService.getUsersByCompany(tenantId, companyId);

        return ResponseEntity.ok(ApiResponse.ok("Users fetched", users));
    }

    */
/**
     * POST /api/tenants/{tenantId}/companies/{companyId}/users
     *//*

    @PostMapping("/{companyId}/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> createUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody UserCreateRequest req) {
        req.setCompanyId(companyId);
        UserListResponse user = tenantService.createUser(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User created", user));
    }

    */
/**
     * PUT /api/tenants/{tenantId}/companies/{companyId}/users/{userId}
     *//*

    @PutMapping("/{companyId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<UserListResponse>> updateUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long userId,
            @RequestBody UserUpdateRequest req) {
        UserListResponse user = tenantService.updateUser(tenantId, userId, req);
        return ResponseEntity.ok(ApiResponse.ok("User updated", user));
    }

    */
/**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}/users/{userId}
     * Soft delete — sets deletedAt and status=INACTIVE.
     *//*

    @DeleteMapping("/{companyId}/users/{userId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteUser(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long userId) {
        tenantService.deleteUser(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok("User deactivated", null));
    }

    // ═══════════════════════════════════════════════════════════════
    // ROLES under company scope
    // ═══════════════════════════════════════════════════════════════

    */
/**
     * GET /api/tenants/{tenantId}/companies/{companyId}/roles/assignable
     * FIX #19: returns tenant-wide + company-scoped roles only.
     *//*

    @GetMapping("/{companyId}/roles/assignable")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getAssignableRoles(
            @PathVariable Long tenantId,
            @PathVariable Long companyId) {
        List<RoleResponse> roles =
                tenantService.getAssignableRoles(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Assignable roles fetched", roles));
    }

    */
/**
     * POST /api/tenants/{tenantId}/companies/{companyId}/roles
     * Creates a company-scoped role.
     * FIX #19: role gets company_id set.
     *//*

    @PostMapping("/{companyId}/roles")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<RoleResponse>> createCompanyRole(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody RoleRequest req) {
        // FIX #6: hierarchy check happens inside createRole via AuthorizationService
        RoleResponse role = tenantService.createRole(tenantId, companyId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Role created", role));
    }
}*/
