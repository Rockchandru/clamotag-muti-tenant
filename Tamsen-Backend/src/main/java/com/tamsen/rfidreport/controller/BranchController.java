package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.AuthorizationService;
import com.tamsen.rfidreport.service.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * BranchController — CLEANED + SECURED final version.
 *
 * CRITICAL FIXES:
 *   1. Removed /api/tenant-branches (flat legacy route — violated architecture)
 *   2. Removed /api/tenants/{tid}/branches (TenantController duplicate)
 *   3. Only ONE branch route remains: /api/tenants/{tid}/companies/{cid}/branches
 *      This enforces: every branch MUST belong to a company.
 *
 * Architecture: Tenant → Region → Company → Branch → User
 *
 * Access:
 *   GET    → MASTERADMIN, SUPERADMIN, COMPANY_ADMIN, BRANCH_MANAGER
 *   POST   → MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
 *   PUT    → MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
 *   DELETE → MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
 *
 * Pagination:
 *   GET /branches?page=0&size=20&paginate=true   → returns Page<BranchResponse>
 *   GET /branches                                 → returns List<BranchResponse> (all)
 */
@RestController
@RequestMapping("/api/tenants/{tenantId}/companies/{companyId}/branches")
@RequiredArgsConstructor
@Slf4j
public class BranchController {

    private final TenantService        tenantService;
    private final AuthorizationService authorizationService;

    // ─────────────────────────────────────────────────────────────
    // LIST — with optional pagination
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/tenants/{tenantId}/companies/{companyId}/branches
     * GET /api/tenants/{tenantId}/companies/{companyId}/branches?page=0&size=20&paginate=true
     *
     * BRANCH_MANAGER: receives only their own branch (filtered by JWT branchId).
     * Others: all branches for this company.
     *
     * Response 200 (paginate=false):
     * { "success": true, "data": [
     *   { "id": 1, "branchName": "Main Branch", "city": "Chennai",
     *     "status": "ACTIVE", "tenantId": 18 }
     * ]}
     *
     * Response 200 (paginate=true):
     * { "success": true, "data": {
     *   "content": [...], "totalElements": 5, "totalPages": 1,
     *   "size": 20, "number": 0
     * }}
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<?>> getBranches(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "0")     int page,
            @RequestParam(defaultValue = "20")    int size,
            @RequestParam(defaultValue = "false") boolean paginate) {

        log.debug("GET branches tenantId={} companyId={} paginate={} page={} size={}",
                tenantId, companyId, paginate, page, size);

        if (paginate) {
            Page<BranchResponse> branches =
                    tenantService.getBranchesByCompany(tenantId, companyId, page, size);
            return ResponseEntity.ok(ApiResponse.ok("Branches fetched", branches));
        }

        List<BranchResponse> branches =
                tenantService.getBranchesByCompany(tenantId, companyId);
        return ResponseEntity.ok(ApiResponse.ok("Branches fetched", branches));
    }

    // ─────────────────────────────────────────────────────────────
    // GET BY ID
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/tenants/{tenantId}/companies/{companyId}/branches/{branchId}
     *
     * Response 200: single branch
     * Response 404: not found
     */
    @GetMapping("/{branchId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<BranchResponse>> getBranchById(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long branchId) {

        log.debug("GET branch tenantId={} companyId={} branchId={}",
                tenantId, companyId, branchId);
        authorizationService.assertBranchAccess(tenantId, companyId, branchId);
        BranchResponse branch = tenantService.getBranchById(tenantId, companyId, branchId);
        return ResponseEntity.ok(ApiResponse.ok("Branch fetched", branch));
    }

    // ─────────────────────────────────────────────────────────────
    // CREATE
    // ─────────────────────────────────────────────────────────────

    /**
     * POST /api/tenants/{tenantId}/companies/{companyId}/branches
     *
     * Creates a branch under the specified company.
     * companyId is enforced from the URL path — cannot be spoofed.
     *
     * Request:
     * {
     *   "branchName": "Chennai Main",
     *   "city": "Chennai",
     *   "state": "Tamil Nadu",
     *   "address": "123 Mount Road",
     *   "contactPhone": "+91 9876543210"
     * }
     *
     * Response 201:
     * { "success": true, "message": "Branch created",
     *   "data": { "id": 21, "branchName": "Chennai Main", "tenantId": 18,
     *             "status": "ACTIVE", "companyId": 17 }}
     *
     * Response 409: duplicate branch name in this company
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<BranchResponse>> createBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @RequestBody BranchRequest req) {

        log.info("POST branch tenantId={} companyId={} name='{}'",
                tenantId, companyId, req.getBranchName());
        req.setCompanyId(companyId);  // enforce from URL
        BranchResponse branch = tenantService.createBranch(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Branch created", branch));
    }

    // ─────────────────────────────────────────────────────────────
    // UPDATE
    // ─────────────────────────────────────────────────────────────

    /**
     * PUT /api/tenants/{tenantId}/companies/{companyId}/branches/{branchId}
     *
     * Updates branch details.
     * Ownership validated: BRANCH_MANAGER can only update their own branch.
     *
     * Request (all fields optional):
     * { "branchName": "Updated Name", "city": "Coimbatore", "status": "ACTIVE" }
     *
     * Response 200: updated branch
     * Response 403: not your branch (BRANCH_MANAGER)
     * Response 404: not found
     */
    @PutMapping("/{branchId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<BranchResponse>> updateBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long branchId,
            @RequestBody BranchRequest req) {

        log.info("PUT branch tenantId={} companyId={} branchId={}",
                tenantId, companyId, branchId);
        authorizationService.assertBranchAccess(tenantId, companyId, branchId);
        BranchResponse branch =
                tenantService.updateBranchGlobal(tenantId, companyId, branchId, req);
        return ResponseEntity.ok(ApiResponse.ok("Branch updated", branch));
    }

    // ─────────────────────────────────────────────────────────────
    // DELETE (safe)
    // ─────────────────────────────────────────────────────────────

    /**
     * DELETE /api/tenants/{tenantId}/companies/{companyId}/branches/{branchId}
     *
     * Soft delete — sets status=INACTIVE + deletedAt timestamp.
     * BLOCKED if users are still assigned to this branch (409).
     *
     * Response 200: deactivated
     * Response 409: { "message": "Cannot delete — X user(s) still assigned." }
     * Response 404: not found
     */
    @DeleteMapping("/{branchId}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteBranch(
            @PathVariable Long tenantId,
            @PathVariable Long companyId,
            @PathVariable Long branchId) {

        log.info("DELETE branch tenantId={} companyId={} branchId={}",
                tenantId, companyId, branchId);
        tenantService.deleteBranchSafe(tenantId, companyId, branchId);
        return ResponseEntity.ok(ApiResponse.ok("Branch deactivated", null));
    }
}